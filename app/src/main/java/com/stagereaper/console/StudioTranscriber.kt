package com.stagereaper.console

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import alphaTab.model.Score
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * v7.0 Estúdio — Etapa 7.4: conversor offline de áudio → partitura, tablatura e cifras.
 *
 * Fontes de áudio:
 *  • VS (padrão, sem download): vs_cache lido em blocos em C++, Mid/Side + bandas, Basic Pitch embutido.
 *  • Stems importados (0 MB): WAV/MP3 por instrumento (Suno, DAW), alinhados ao VS por correlação.
 *  • Separador neural opcional (HTDemucs 4 ou 6 stems, baixado uma vez do Release do GitHub).
 *
 * Em todos os casos: notas e golpes → posições musicais pela grade REAL do `.beatmap` v5 → mesma montagem de
 * partitura do importador `.mid` (resolvedor de braço por programação dinâmica) → `score.gp` canônico.
 */
object StudioTranscriber {

    enum class Source(val label: String, val needsVs: Boolean) {
        MIX("VS (Mid/Side, rápido)", true),
        STEMS("Stems importados", false),
        NEURAL_FAST("IA Rápido (4 stems)", true),
        NEURAL_HD("IA Estúdio HD (6 stems)", true)
    }

    enum class Part(val label: String, val program: Int) {
        GUITAR("Guitarra", 29),
        BASS("Baixo", 33),
        DRUMS("Bateria", 0),
        KEYS("Teclado", 0),
        VOCALS("Voz (melodia)", 53),
        OTHER("Outros", 48),
        CHORDS("Cifra", 0);

        companion object {
            val INSTRUMENTS = listOf(GUITAR, BASS, DRUMS, KEYS, VOCALS, OTHER)

            /** Papel sugerido pelo nome do arquivo do stem (Suno/DAW). */
            fun guess(fileName: String): Part {
                val n = fileName.lowercase(Locale.ROOT)
                return when {
                    Regex("drum|bateria|perc|kit").containsMatchIn(n) -> DRUMS
                    Regex("bass|baixo").containsMatchIn(n) -> BASS
                    Regex("vocal|voz|voice|vox|lead ?vox|backing").containsMatchIn(n) -> VOCALS
                    Regex("guit|gtr|violao|violão").containsMatchIn(n) -> GUITAR
                    Regex("piano|key|teclad|synth|organ|orgao|órgão").containsMatchIn(n) -> KEYS
                    else -> OTHER
                }
            }
        }
    }

    class StemInput(val uri: Uri, val name: String, val role: Part?)

    class Request(
        val songId: String,
        val title: String,
        val artist: String,
        val vsPcmPath: String?,
        val beatMapJson: String?,
        val source: Source,
        val parts: Set<Part>,
        val stems: List<StemInput>,
        val accel: StudioAccel,
        val reuseSeparatedStems: Boolean,
        /** v7.4: usar a grade neural (Beat This!) quando ela encaixar melhor nos ataques do que o .beatmap. */
        val neuralGrid: Boolean = true,
        /** v6.2: motor escolhido por pista; v7.1: é a ÚNICA fonte (pista sem motor = motor embutido, ver [TxPlan]). */
        val engines: Map<Part, TxEngine> = emptyMap(),
        /** v6.2: variante do MuScriptor escolhida (null = a do perfil). */
        val muVariant: StudioMuScriptorStore.Variant? = null,
        /** v7.1 (6b): compassos (1 = primeiro da partitura) marcados como solo para o re-scan cirúrgico. */
        val soloBars: List<IntRange> = emptyList(),
        /** v7.4: perfil/chaves do pós-processamento (as redes rodam igual; ver [TxCalibPipeline]). */
        val calib: TxCalibSettings = TxCalibSettings.CALIBRATED,
        /** v7.6.7: nome do VS transcrito (vai no topo do relatório junto com a impressão digital do áudio). */
        val vsTitle: String? = null
    )

    /** [gridJson]: grade usada na transcrição (.beatmap, neural ou fixa), salva em `grid.json` para a sincronia do cursor. */
    /**
     * V6.8: aviso fixo no topo do relatório (âmbar = MuScriptor desceu de variante; vermelho = caiu no Basic Pitch).
     * Vai como linha marcada do próprio relatório, então chega à tela pelo mesmo caminho (serviço → StageScoreScreen).
     */
    object TxAlert {
        private const val AMBER = "\u0001amber\u0001"
        private const val RED = "\u0001red\u0001"
        fun tag(level: MuBudget.Alert, text: String): String = (if (level == MuBudget.Alert.RED) RED else AMBER) + text
        fun parse(line: String): Pair<MuBudget.Alert?, String> = when {
            line.startsWith(RED) -> MuBudget.Alert.RED to line.removePrefix(RED)
            line.startsWith(AMBER) -> MuBudget.Alert.AMBER to line.removePrefix(AMBER)
            else -> null to line
        }
    }

    class Outcome(val score: Score, val barOffset: Int, val cifra: List<String>?, val report: List<String>, val gridJson: String?,
                  /** v6.4: linha do tempo da cifra (acordes, compassos, blocos de voz) para o modo Cifra Club. */
                  val cifraSync: CifraSync? = null)

    /** Notas em segundos da linha do tempo do VS. */
    /** [bend]: semitons do bend (0 = nenhum); [vibrato]: vibrato marcado (v6.4, guitarra pelo PESTO). */
    /** v7.4: [expr] = Voz 2 / Let Ring / bend / vibrato decididos pelo pós-processamento calibrado (null = nota simples). */
    class TxNote(val start: Double, val end: Double, val key: Int, val velocity: Int, val expr: TxExpr? = null)

    // ------------------------------------------------------------------------------------------------
    // Basic Pitch
    // ------------------------------------------------------------------------------------------------

    /** Stem de bateria em 44,1 kHz banda cheia (entrada do ADTOF), gravado junto dos stems da IA. */
    private const val DRUMS_44K = "drums_44k.f32"
    private const val BP_SAMPLES = 43844
    private const val BP_OVERLAP_LEN = 30 * 256
    private const val BP_HOP = BP_SAMPLES - BP_OVERLAP_LEN
    private const val BP_FRAMES = 172
    private const val BP_KEEP = BP_FRAMES - 30
    private const val BP_KEYS = 88
    private const val BP_BATCH = 4
    private const val BP_INPUT = "serving_default_input_2:0"
    private const val BP_NOTE = "StatefulPartitionedCall:1"
    private const val BP_ONSET = "StatefulPartitionedCall:2"
    private const val BP_FPS = 22050.0 / 256.0

    class BpOut(val note: FloatArray, val onset: FloatArray, val frames: Int)

    private suspend fun runBasicPitch(session: OrtSession, audio: FloatArray, onWindow: (Int, Int) -> Unit): BpOut {
        val padded = FloatArray(BP_OVERLAP_LEN / 2 + audio.size)
        System.arraycopy(audio, 0, padded, BP_OVERLAP_LEN / 2, audio.size)
        val windows = (padded.size + BP_HOP - 1) / BP_HOP
        val total = windows * BP_KEEP
        val note = FloatArray(total * BP_KEYS)
        val onset = FloatArray(total * BP_KEYS)
        val env = StudioOnnx.env
        val batchMax = DevicePerformanceProfile.active.bpBatch.coerceIn(1, BP_BATCH)
        val inBuf = ByteBuffer.allocateDirect(batchMax * BP_SAMPLES * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        var w = 0
        while (w < windows) {
            coroutineContext.ensureActive()
            val b = minOf(batchMax, windows - w)
            inBuf.clear()
            for (i in 0 until b) {
                val start = (w + i) * BP_HOP
                val n = minOf(BP_SAMPLES, padded.size - start)
                inBuf.put(padded, start, n)
                repeat(BP_SAMPLES - n) { inBuf.put(0f) }
            }
            inBuf.flip()
            OnnxTensor.createTensor(env, inBuf, longArrayOf(b.toLong(), BP_SAMPLES.toLong(), 1L)).use { input ->
                session.run(mapOf(BP_INPUT to input)).use { res ->
                    val n = (res.get(BP_NOTE).get() as OnnxTensor).floatBuffer
                    val o = (res.get(BP_ONSET).get() as OnnxTensor).floatBuffer
                    for (i in 0 until b) {
                        for (f in 0 until BP_KEEP) {
                            val src = (i * BP_FRAMES + f + 15) * BP_KEYS
                            val dst = ((w + i) * BP_KEEP + f) * BP_KEYS
                            n.position(src); n.get(note, dst, BP_KEYS)
                            o.position(src); o.get(onset, dst, BP_KEYS)
                        }
                    }
                }
            }
            w += b
            onWindow(w, windows)
        }
        val expected = floor(audio.size.toDouble() / BP_HOP * BP_KEEP).toInt().coerceIn(1, total)
        return BpOut(note.copyOf(expected * BP_KEYS), onset.copyOf(expected * BP_KEYS), expected)
    }

    private fun fuseMax(a: BpOut, b: BpOut): BpOut {
        val n = minOf(a.frames, b.frames)
        val note = FloatArray(n * BP_KEYS) { max(a.note[it], b.note[it]) }
        val onset = FloatArray(n * BP_KEYS) { max(a.onset[it], b.onset[it]) }
        return BpOut(note, onset, n)
    }

    private class PitchProfile(val minMidi: Int, val maxMidi: Int, val mono: Int)

    private fun profileFor(part: Part, source: Source): PitchProfile = when (part) {
        Part.GUITAR -> PitchProfile(40, 88, 3)
        Part.BASS -> if (source == Source.MIX) PitchProfile(28, 52, 1) else PitchProfile(28, 67, 1)
        Part.KEYS -> PitchProfile(21, 108, 3)
        Part.VOCALS -> PitchProfile(40, 84, 2)
        else -> PitchProfile(36, 96, 3)
    }

    /**
     * Re-articulação: num stem isolado, um ataque no meio de uma nota longa divide a nota (palhetada abafada em
     * semicolcheia vira notas repetidas, como na TAB). Nunca na mixagem completa: lá a bateria dividiria tudo.
     */
    private fun splitAtOnsets(notes: List<TxNote>, onsetsSec: FloatArray, shiftSec: Double): List<TxNote> {
        if (onsetsSec.isEmpty()) return notes
        val on = DoubleArray(onsetsSec.size) { onsetsSec[it] - shiftSec }
        val out = ArrayList<TxNote>(notes.size * 2)
        for (n in notes) {
            var start = n.start
            var idx = java.util.Arrays.binarySearch(on, n.start + 0.06).let { if (it < 0) -it - 1 else it }
            while (idx < on.size && on[idx] < n.end - 0.06) {
                out.add(TxNote(start, on[idx], n.key, n.velocity))
                start = on[idx]
                idx++
            }
            out.add(TxNote(start, n.end, n.key, n.velocity))
        }
        return out
    }

    private fun notesFrom(bp: BpOut, part: Part, source: Source, minFrames: Int, shiftSec: Double): List<TxNote> {
        val p = profileFor(part, source)
        val raw = StudioTranscribeNative.basicPitchNotes(bp.note, bp.onset, bp.frames, 0.5f, 0.3f, minFrames, p.minMidi, p.maxMidi, p.mono)
        val out = ArrayList<TxNote>(raw.size / 4)
        var i = 0
        while (i + 3 < raw.size) {
            val vel = (40 + raw[i + 3] * 87f).roundToInt().coerceIn(1, 127)
            out.add(TxNote(raw[i] - shiftSec, raw[i + 1] - shiftSec, raw[i + 2].toInt(), vel))
            i += 4
        }
        return out
    }

    // ------------------------------------------------------------------------------------------------
    // Demucs
    // ------------------------------------------------------------------------------------------------

    private const val DEMUCS_SEG = 343980
    private const val DEMUCS_BINS = 2048
    private const val DEMUCS_FRAMES = 336

    private suspend fun runDemucs(
        context: Context, pack: StudioModelStore.Pack, vsPcm: String, outDir: File, accel: StudioAccel,
        report: MutableList<String>, progress: (Float, String) -> Unit,
        /** v7.2.1: arquivos estéreo 44,1 kHz (um por fonte) para o mixer de stems; null = só a saída de sempre. */
        stereoSink: List<File>? = null
    ) {
        val sources = pack.sources.size
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        check(mi.availMem > 1_200L * 1024 * 1024) {
            "Pouca memória livre (${mi.availMem / (1024 * 1024)} MB). Feche outros apps e tente de novo."
        }
        progress(0.02f, "Preparando o áudio para o separador (${pack.label})…")
        val ultra = DemucsPlan.isUltra(context)
        val passes = DemucsPlan.passes(pack, ultra)
        val handle = StudioTranscribeNative.demucsCreate(vsPcm, 2, sources, DemucsPlan.overlapHalf(pack))
        check(handle != 0L) { "Memória insuficiente para separar esta música." }
        // v7.6.5: na transcrição, a MESMA separação grava também os stems de reprodução numa pasta provisória; eles só
        // são publicados (StudioStems.publishFromTranscription) depois que a transcrição inteira for salva
        val sink = stereoSink ?: StudioStems.stagingSink(outDir.parentFile, pack, vsPcm)
        try {
            if (sink != null && !StudioTranscribeNative.demucsSetStereoSink(handle, sink.map { it.absolutePath })) {
                check(stereoSink == null) { "Não foi possível criar os arquivos dos stems." }
                StudioStems.dropStaging(outDir.parentFile)
            }
            val model = StudioModelStore.file(context, pack).absolutePath
            StudioOnnx.open(null, model, accel, lowMemory = true,
                ortThreadsWithXnn = XnnPolicy.demucsOrtThreads(StudioOnnx.threads(Int.MAX_VALUE))).use { s ->
                val env = StudioOnnx.env
                // V6.8: entradas/saídas (~96 MB no 6 stems) em memória nativa, devolvidas no finally — antes eram
                // allocateDirect (heap Java no Android) e ficavam esperando o GC quando o MuScriptor abria em seguida
                val buffers = ArrayList<ByteBuffer>(4)
                fun direct(floats: Long): ByteBuffer = (StudioTranscribeNative.directAlloc(floats * 4)
                    ?: throw OutOfMemoryError("Memória insuficiente para separar esta música.")).also { buffers.add(it) }
                try {
                    val mix = direct(2L * DEMUCS_SEG)
                    val spec = direct(4L * DEMUCS_BINS * DEMUCS_FRAMES)
                    val specOut = direct(sources.toLong() * 4 * DEMUCS_BINS * DEMUCS_FRAMES)
                    val waveOut = direct(sources.toLong() * 2 * DEMUCS_SEG)
                    val tMix = OnnxTensor.createTensor(env, mix.asFloatBuffer(), longArrayOf(1, 2, DEMUCS_SEG.toLong()))
                    val tSpec = OnnxTensor.createTensor(env, spec.asFloatBuffer(), longArrayOf(1, 4, DEMUCS_BINS.toLong(), DEMUCS_FRAMES.toLong()))
                    val tSpecOut = OnnxTensor.createTensor(env, specOut.asFloatBuffer(),
                        longArrayOf(1, sources.toLong(), 4, DEMUCS_BINS.toLong(), DEMUCS_FRAMES.toLong()))
                    val tWaveOut = OnnxTensor.createTensor(env, waveOut.asFloatBuffer(), longArrayOf(1, sources.toLong(), 2, DEMUCS_SEG.toLong()))
                    try {
                        val segments = StudioTranscribeNative.demucsSegments(handle)
                        val t0 = SystemClock.elapsedRealtime()
                        for (k in 0 until segments) {
                            coroutineContext.ensureActive()
                            StageThermal.cooldown(context)   // V7.5 (auditoria C7): Demucs respeita o calor
                            for (pass in 0 until passes) {
                                val swap = DemucsPlan.swapLR(pass)
                                check(StudioTranscribeNative.demucsPrepare(handle, k, mix, spec, swap)) { "Falha ao preparar a janela ${k + 1}" }
                                s.session.run(mapOf("mix" to tMix, "spec" to tSpec), mapOf("spec_out" to tSpecOut, "wave_out" to tWaveOut))
                                    .use { }
                                check(StudioTranscribeNative.demucsConsume(handle, k, specOut, waveOut, swap, DemucsPlan.finalPass(pass, passes))) {
                                    "Falha ao montar a janela ${k + 1}"
                                }
                            }
                            val elapsed = (SystemClock.elapsedRealtime() - t0) / 1000.0
                            val eta = elapsed / (k + 1) * (segments - k - 1)
                            progress(0.05f + 0.6f * (k + 1) / segments,
                                String.format(Locale.US, "Separando stems: janela %d de %d · faltam ~%s", k + 1, segments, formatEta(eta)))
                        }
                        val total = (SystemClock.elapsedRealtime() - t0) / 1000.0
                        report.add(String.format(Locale.US, "Separação: %d janelas de 7,8 s em %.0f s (%.1f s/janela) · %s · %s",
                            segments, total, total / max(1, segments), s.accelerator, DemucsPlan.overlapLabel(pack, ultra)))
                    } finally {
                        tMix.close(); tSpec.close(); tSpecOut.close(); tWaveOut.close()
                    }
                } finally {
                    buffers.forEach { StudioTranscribeNative.directFree(it) }
                }
            }
            if (sink != null && !StudioTranscribeNative.demucsCloseStereoSink(handle)) {
                check(stereoSink == null) { "Falha ao gravar os stems (espaço cheio?)." }
                StudioStems.dropStaging(outDir.parentFile)
            }
            outDir.mkdirs()
            pack.sources.forEachIndexed { i, name ->
                check(StudioTranscribeNative.demucsWriteSource(handle, i, File(outDir, "$name.f32").absolutePath)) {
                    "Falha ao gravar o stem $name"
                }
            }
            // Bateria também em 44,1 kHz banda cheia (ADTOF): chimbal e pratos vivem acima de 11 kHz
            val drums = pack.sources.indexOf("drums")
            if (drums >= 0) check(StudioTranscribeNative.demucsWriteSource44k(handle, drums, File(outDir, DRUMS_44K).absolutePath)) {
                "Falha ao gravar o stem de bateria (44,1 kHz)"
            }
        } finally {
            StudioTranscribeNative.demucsFree(handle)
        }
    }

    /** v7.0: temperatura da bateria e primeiro plano, lidos antes de cada bloco do MuScriptor (governador térmico). */
    /** v7.6.6: RAM livre, limite de memória baixa e total do aparelho (para o orçamento do MuScriptor). */
    private fun muMem(am: android.app.ActivityManager): MuBudget.Mem {
        val mi = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return MuBudget.Mem(mi.availMem, mi.threshold, mi.totalMem)
    }

    private fun muSense(context: Context): MuThreads.Reading {
        // V7.5 (auditoria C6): bateria + status térmico do sistema (adianta o corte)
        val tempC = StageThermal.effectiveTempC(context)
        val info = android.app.ActivityManager.RunningAppProcessInfo()
        val importance = runCatching { android.app.ActivityManager.getMyMemoryState(info); info.importance }
            .getOrDefault(android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
        // V7.5 (S25 F8): serviço em primeiro plano (125) não é "segundo plano" e só o modo Frio corta por isso
        val background = ThermalLadder.isBackground(importance, StudioThermalMode.active)
        return MuThreads.Reading(tempC, background, status = StageThermal.status(context))
    }

    private fun formatEta(sec: Double): String {
        val s = sec.roundToInt().coerceAtLeast(0)
        return if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s"
    }

    // ------------------------------------------------------------------------------------------------
    // Pipeline
    // ------------------------------------------------------------------------------------------------

    /**
     * v7.2.1: separação para o mixer de stems. Usa a MESMA pasta/carimbo da transcrição (a próxima transcrição com
     * "reaproveitar stems" não separa de novo) e grava também a saída estéreo 44,1 kHz em [stereoSink].
     */
    internal suspend fun separateForStems(
        context: Context, songId: String, pack: StudioModelStore.Pack, vsPcm: String, accel: StudioAccel,
        stereoSink: List<File>, report: MutableList<String>, progress: (Float, String) -> Unit
    ) {
        val dir = StemCache.dir(context, songId, pack)
        dir.deleteRecursively()
        runDemucs(context, pack, vsPcm, dir, accel, report, progress, stereoSink)
        File(dir, StemCache.STAMP).writeText(StemCache.stampJson(File(vsPcm), pack))
    }

    /** Pasta de trabalho (cache: o Android pode limpar; nada aqui entra no Backup). */
    fun workDir(context: Context, songId: String): File = File(File(context.cacheDir, "studio_tx"), songId)

    /** Stems separados pela IA ainda válidos para este VS? */
    /** v7.1 (Frente 6a): há stems da IA em cache para este VS (HD ou Rápido)? */
    fun stemsForBeatMap(context: Context, songId: String, vsPcmPath: String?): File? =
        listOf(StudioModelStore.Pack.HD, StudioModelStore.Pack.FAST).firstOrNull { cachedNeuralStems(context, songId, it, vsPcmPath) }
            ?.let { StemCache.dir(context, songId, it) }

    /**
     * v7.1 (Frente 6a): "Recalibrar BPM / Tempo 1 com stems" — reaproveita bateria (44,1 kHz) + baixo (22,05 kHz) já
     * separados, sem nova separação. Devolve o .beatmap v5 ou null (sem stems / mapa não utilizável).
     */
    fun stemBeatMap(context: Context, songId: String, vsPcmPath: String?): String? {
        val dir = stemsForBeatMap(context, songId, vsPcmPath) ?: return null
        val drums = File(dir, DRUMS_44K).takeIf { it.isFile && it.length() > 0 } ?: return null
        val bass = File(dir, "bass.f32").takeIf { it.isFile && it.length() > 0 }
        val vsFrames = vsPcmPath?.let { File(it).length() / 4 } ?: -1L // s16le estéreo 48 kHz = 4 bytes por quadro
        return StudioTranscribeNative.stemBeatMap(drums.absolutePath, 44100, bass?.absolutePath, 22050, vsFrames).takeIf { it.isNotBlank() }
    }

    /** V7.5 (S25 G5): carimbo com data do VS + integridade dos arquivos, em pasta persistente ([StemCache]). */
    fun cachedNeuralStems(context: Context, songId: String, pack: StudioModelStore.Pack, vsPcmPath: String?): Boolean =
        StemCache.isValid(context, songId, pack, vsPcmPath, DRUMS_44K)

    suspend fun run(context: Context, req: Request, progress: (Float, String) -> Unit): Outcome = withContext(Dispatchers.Default) {
        val started = SystemClock.elapsedRealtime()
        val report = mutableListOf<String>()
        val work = workDir(context, req.songId).apply { mkdirs() }
        // V7.5 (S25): modo térmico do usuário vale para o job inteiro (teto do ONNX + degraus do MuScriptor)
        StudioThermalMode.active = StudioThermalMode.load(context)
        runCatching { DevicePerformanceProfile.hardware(context) }.getOrNull()?.let { hw ->
            report.add(DeviceTiers.line(DeviceTiers.policy(hw.totalRamGb, hw.cores, android.os.Build.VERSION.SDK_INT)))
        }
        report.add("Modo térmico: ${StudioThermalMode.active.label} · ONNX até " +
            "${StudioThermalMode.onnxCap(DevicePerformanceProfile.active, Runtime.getRuntime().availableProcessors())} threads.")
        var grid = TxGrid.from(req.beatMapJson)
        var gridJson: String? = null
        val vsPcm = req.vsPcmPath?.takeIf { File(it).isFile }
        if (req.source.needsVs) checkNotNull(vsPcm) { "Esta música não tem VS vinculado no Setlist." }

        // v7.1 (Frente 1): plano de motores montado antes de qualquer áudio — só roda o que está no "Motor por pista"
        val plan = TxPlan.build(req.source, req.parts, req.engines, { it.available(context) }, hasVs = vsPcm != null,
            neuralGrid = req.neuralGrid, beatThisInstalled = StudioModelStore.isInstalled(context, StudioModelStore.Pack.BEAT_THIS),
            soloRescan = req.soloBars.isNotEmpty())
        val ledger = plan.ledger()
        for (s in plan.substitutions) ledger.fallbacks.add(s)

        // 1) Áudio por instrumento (mono 22,05 kHz) + deslocamento em relação ao VS
        val adtofOn = plan.allows(TxPlan.Kind.ADTOF, Part.DRUMS) && StudioModelStore.isInstalled(context, StudioModelStore.Pack.ADTOF)
        val tracks = ArrayList<Track>()
        var chordPaths = listOf<String>()
        var chordShift = 0.0
        var sideForGuitar: String? = null
        when (req.source) {
            Source.MIX -> {
                progress(0.03f, "Lendo o VS em blocos e separando Centro (L+R) e Lados (L−R)…")
                val mid = File(work, "mid.f32").absolutePath
                val side = File(work, "side.f32").absolutePath
                check(StudioTranscribeNative.midSide(vsPcm!!, 2, mid, side)) { "Falha ao ler o VS do cache." }
                var mix44: String? = null
                if (adtofOn) {
                    val f = File(work, "mix44.f32").absolutePath
                    if (StudioTranscribeNative.pcmToMono44k(vsPcm, 2, f)) mix44 = f
                }
                for (p in req.parts) if (p != Part.CHORDS) tracks.add(Track(p, mid, 0.0, false, if (p == Part.DRUMS) mix44 else null))
                sideForGuitar = side
                chordPaths = listOf(mid)
                report.add("Fonte: VS completo — Centro (voz, baixo, bumbo, caixa) e Lados (guitarras dobradas, pratos).")
            }
            Source.STEMS -> {
                check(req.stems.any { it.role != null }) { "Escolha pelo menos um stem com instrumento definido." }
                var vsMid: String? = null
                if (vsPcm != null) {
                    progress(0.03f, "Lendo o VS para alinhar os stems…")
                    val mid = File(work, "mid.f32").absolutePath
                    val side = File(work, "side.f32").absolutePath
                    if (StudioTranscribeNative.midSide(vsPcm, 2, mid, side)) vsMid = mid
                }
                val usable = req.stems.filter { it.role != null }
                usable.forEachIndexed { i, stem ->
                    val role = stem.role ?: return@forEachIndexed
                    coroutineContext.ensureActive()
                    progress(0.05f + 0.15f * i / usable.size, "Decodificando o stem ${i + 1} de ${usable.size}: ${stem.name}")
                    val pcm = StageStudioExtensions.decodeUriToStereo48k(context, stem.uri)
                        ?: error("Não foi possível decodificar o stem \"${stem.name}\".")
                    val pcmFile = File(work, "stem_$i.pcm")
                    writePcm(pcmFile, pcm)
                    val out = File(work, "stem_$i.f32").absolutePath
                    val ok = StudioTranscribeNative.pcmToMono22k(pcmFile.absolutePath, 2, out)
                    var out44: String? = null
                    if (ok && role == Part.DRUMS && adtofOn) {
                        val f = File(work, "stem_${i}_44k.f32").absolutePath
                        if (StudioTranscribeNative.pcmToMono44k(pcmFile.absolutePath, 2, f)) out44 = f
                    }
                    pcmFile.delete()
                    check(ok) { "Falha ao converter o stem \"${stem.name}\"." }
                    var shift = 0.0
                    if (vsMid != null) {
                        val a = StudioTranscribeNative.align(vsMid, out, 5.0)
                        // Só corrige com evidência: stems exportados juntos com a mix costumam estar em 0 ms
                        if (a.size == 2 && a[1] >= 0.05 && kotlin.math.abs(a[0]) >= 0.003) shift = a[0]
                        report.add(String.format(Locale.US, "Stem \"%s\" → %s · alinhamento %+.0f ms (confiança %.2f)",
                            stem.name, role.label, a.getOrElse(0) { 0.0 } * 1000, a.getOrElse(1) { 0.0 }))
                    } else {
                        report.add("Stem \"${stem.name}\" → ${role.label} (sem VS: tempo do próprio stem)")
                    }
                    tracks.add(Track(role, out, shift, true, out44))
                }
                val chordTrack = tracks.firstOrNull { it.part == Part.GUITAR } ?: tracks.firstOrNull { it.part == Part.KEYS }
                    ?: tracks.firstOrNull { it.part == Part.OTHER } ?: tracks.firstOrNull { it.part != Part.DRUMS }
                chordPaths = listOfNotNull(chordTrack?.path) + tracks.filter { it.part == Part.BASS && it !== chordTrack }.map { it.path }.take(1)
                chordShift = chordTrack?.shiftSec ?: 0.0
                tracks.removeAll { it.part !in req.parts }
            }
            Source.NEURAL_FAST, Source.NEURAL_HD -> {
                val pack = if (req.source == Source.NEURAL_FAST) StudioModelStore.Pack.FAST else StudioModelStore.Pack.HD
                check(StudioModelStore.isInstalled(context, pack)) { "Baixe o ${pack.label} antes de usar o separador neural." }
                val dir = StemCache.dir(context, req.songId, pack)
                if (req.reuseSeparatedStems && cachedNeuralStems(context, req.songId, pack, vsPcm)) {
                    report.add("Stems da IA reaproveitados (mesmo VS, mesmo pacote).")
                    ledger.ran(TxPlan.Kind.DEMUCS, null, "stems reaproveitados do cache (sem nova separação)")
                } else {
                    dir.deleteRecursively()
                    val t0 = SystemClock.elapsedRealtime()
                    runDemucs(context, pack, vsPcm!!, dir, req.accel, report, progress)
                    ledger.ran(TxPlan.Kind.DEMUCS, null, String.format(Locale.US, "%.0f s", (SystemClock.elapsedRealtime() - t0) / 1000.0))
                    File(dir, StemCache.STAMP).writeText(StemCache.stampJson(File(vsPcm), pack))
                }
                fun stem(name: String) = File(dir, "$name.f32").absolutePath
                val hd = pack == StudioModelStore.Pack.HD
                for (p in req.parts) {
                    val path = when (p) {
                        Part.DRUMS -> stem("drums")
                        Part.BASS -> stem("bass")
                        Part.VOCALS -> stem("vocals")
                        Part.GUITAR -> if (hd) stem("guitar") else stem("other")
                        Part.KEYS -> if (hd) stem("piano") else stem("other")
                        Part.OTHER -> stem("other")
                        Part.CHORDS -> null
                    } ?: continue
                    if (p == Part.DRUMS) {
                        // V7.5 (S25 F6): ADTOF volta a DETECTAR no stem de bateria; o VS completo só confirma o transiente
                        // dos pratos (stem abafado). No VS inteiro a distorção cobre o chimbal: Dragon Ring saiu com
                        // chimbal 46 × ride 292 × crash 237 (o 93951c2 trocou a entrada do modelo)
                        val stem44 = File(dir, DRUMS_44K).absolutePath
                        val full44 = File(work, "mix44.f32").absolutePath.takeIf { f ->
                            adtofOn && (File(f).isFile || StudioTranscribeNative.pcmToMono44k(vsPcm!!, 2, f))
                        }
                        tracks.add(Track(p, path, 0.0, true, stem44, vel44 = stem44, alt44 = full44))
                        if (full44 != null) report.add("Bateria: ADTOF no stem de bateria (44,1 kHz) · transiente dos pratos também no VS completo.")
                        continue
                    }
                    tracks.add(Track(p, path, 0.0, true, null))
                }
                chordPaths = if (hd) listOf(stem("guitar"), stem("piano"), stem("bass")) else listOf(stem("other"), stem("bass"))
                report.add("Fonte: ${pack.label} — " + pack.sources.joinToString(", ") { stemLabel(it) } + ".")
            }
        }

        // 1b) Stem praticamente vazio (ex.: "piano" numa música sem teclado) só geraria notas fantasmas
        if (req.source != Source.MIX) {
            val rms = tracks.map { it.path }.distinct().associateWith { rmsOf(it) }
            val loudest = rms.values.maxOrNull() ?: 0.0
            var silent = tracks.filter { (rms[it.path] ?: 0.0) < 0.12 * loudest }
            // v6.1: música instrumental (stem de voz vazio) — a linha de "Voz" vira a melodia principal, lida do stem
            // "Outros" do Estúdio HD (Spring Yard Zone: F1 0 → 0,35 contra o sax do gabarito)
            val voice = silent.firstOrNull { it.part == Part.VOCALS && it.isolated }
            val otherPath = voice?.let { File(File(it.path).parentFile, "other.f32") }
            if (voice != null && otherPath != null && otherPath.isFile &&
                File(File(voice.path).parentFile, "piano.f32").isFile && rmsOf(otherPath.absolutePath) >= 0.12 * loudest) {
                tracks[tracks.indexOf(voice)] = Track(Part.VOCALS, otherPath.absolutePath, voice.shiftSec, true)
                silent = silent - voice
                report.add("Voz: stem vazio (música instrumental) — melodia principal lida do stem Outros.")
            }
            for (t in silent) report.add(KeysGate.silentLine(t.part, rms[t.path] ?: 0.0))
            tracks.removeAll(silent.toSet())
            chordPaths = chordPaths.filter { (rms[it] ?: rmsOf(it)) >= 0.12 * loudest }
        }

        // 1c) Grade rítmica: .beatmap do Setlist × grade neural (Beat This!) — v7.4: fora do run (DEX), grade refinada
        grid = chooseGrid(context, req, plan, ledger, report, progress, vsPcm, work, tracks, grid)
        // v6.6 (E1): a grade usada nas notas vai SEMPRE para o grid.json (cursor e synth seguem a mesma grade)
        gridJson = grid.json
        if (grid.fallback) report.add("Sem .beatmap confiável: grade fixa de ${grid.bpm.roundToInt()} BPM a partir do início (revise o Tempo 1 no Setlist).")
        val minFrames = (0.6 * grid.sixteenthSec * BP_FPS).roundToInt().coerceIn(4, 11)

        // 2c) v6.2: MuScriptor no VS completo (multi-instrumento, uma passada para todas as pistas que o usam)
        // v7.4: extraído do run (método menor no DEX); os tokens de cada bloco vão para o cache bruto
        val muParts = plan.muParts
        val muRun = runMuScriptor(context, req, muParts, vsPcm, work, report, ledger, progress)
        val muNotes = muRun.notes
        val muVoiceFound = muRun.voiceFound
        val muUsed = muRun.used
        val movedKeys = HashSet<Long>()
        // v6.2: notas de "guitarra" do MuScriptor onde teclado + outros (stems do Estúdio HD) soam ≥ 1,5 × a guitarra são
        // sintetizador rotulado como guitarra (Spring Yard Zone: 1011 → 192 notas falsas; Kiss inalterado) → vão para o
        // teclado se ele também usa o MuScriptor; senão saem da partitura
        val gStem = tracks.firstOrNull { it.part == Part.GUITAR && it.isolated && it.shiftSec == 0.0 }?.path?.let { File(it) }
        val gNotes = muNotes[Part.GUITAR]
        if (gStem != null && gNotes != null && gNotes.isNotEmpty()) {
            val gate = keysGateFiles(gStem, report)
            if (gate != null) {
                val (piano, other) = gate
                val se = FloatArray(gNotes.size * 2) { if (it % 2 == 0) gNotes[it / 2].start.toFloat() else gNotes[it / 2].end.toFloat() }
                val keep = StudioTranscribeNative.dominanceGate(gStem.absolutePath, piano.absolutePath, other.absolutePath, 22050, se, 1f / 1.5f)
                val moved = gNotes.filterIndexed { i, _ -> !keep.getOrElse(i) { true } }
                for (m in moved) movedKeys.add(TxRaw.movedKey(m.key, m.start))
                if (moved.isNotEmpty()) {
                    muNotes[Part.GUITAR] = gNotes.filterIndexed { i, _ -> keep.getOrElse(i) { true } }.toMutableList()
                    if (Part.KEYS in muParts) muNotes.getOrPut(Part.KEYS) { ArrayList() }.addAll(moved)
                    report.add("MuScriptor: ${moved.size} notas de guitarra onde o teclado domina → ${if (Part.KEYS in muParts) "teclado" else "removidas"}.")
                }
            }
        }
        // v6.7 (F1): sem bends/vibrato automáticos. Na guitarra distorcida o PESTO salta para os harmônicos da nota
        // (+700/+1.900 cents): no Kiss os 5 bends marcados caíam em notas certas e as tocavam até 1½ tom acima; com a
        // dobra corrigida ainda sobrava 1 falso, e na mistura sintética com gabarito acertava 0 de 3 bends e 0 de 7 vibratos.
        // Voz pelo MuScriptor só quando ele ouviu voz; música instrumental volta para o PESTO/Basic Pitch (melodia)
        val muHeardVoice = muNotes[Part.VOCALS]?.isNotEmpty() == true && muVoiceFound
        // v6.3: pista do MuScriptor que voltou vazia (ex.: sintetizador rotulado como guitarra, teclado sem notas) cai
        // para o motor embutido em vez de virar uma faixa muda
        // v6.5: a volta ao motor embutido vale só para o TECLADO (synth rotulado como guitarra). Baixo/guitarra sem
        // notas no MuScriptor = instrumento ausente: num violão solo o "baixo" do Basic Pitch era só o polegar do
        // violão vazado para o stem de baixo (ruído).
        val muDone = (muParts.takeIf { muNotes.isNotEmpty() || it.isEmpty() } ?: emptySet())
            .filter { it != Part.VOCALS || muHeardVoice }
            .filter { it != Part.KEYS || muNotes[it]?.isNotEmpty() == true }.toSet()
        // v7.1: fallback registrado (âmbar no topo) só depois do fato
        for (p in muParts - muDone) {
            val why = when {
                muNotes.isEmpty() -> "MuScriptor não rodou/devolveu 0 notas"
                p == Part.VOCALS -> "MuScriptor devolveu 0 notas de voz"
                else -> "MuScriptor devolveu 0 notas"
            }
            val next = when {
                p == Part.DRUMS -> if (plan.allows(TxPlan.Kind.ENERGY_DRUMS, p)) "detector por energia" else null
                p == Part.VOCALS && plan.allows(TxPlan.Kind.PESTO, p) && tracks.any { it.part == Part.VOCALS && it.isolated } -> "PESTO"
                plan.allows(TxPlan.Kind.BASIC_PITCH, p) -> "Basic Pitch"
                else -> null
            }
            if (next != null && tracks.any { it.part == p }) ledger.fellBack(p, TxEngine.MUSCRIPTOR, next, why)
        }

        // 2a) Voz/melodia por f0 neural: principal (Voz = PESTO) ou fallback DEPOIS do MuScriptor (só se ele não ouviu voz).
        // v7.3: passo extraído do run (método menor no DEX); RMVPE Pro (opcional) no stem de voz isolado.
        val voiceCurves = HashMap<String, FloatArray>()
        val voiceNotes = HashMap<Track, FloatArray>()
        val voiceEngine = HashMap<Track, String>()
        val pestoRole = plan.pestoRole()
        val pestoNeeded = when (pestoRole) {
            TxPlan.Role.PRIMARY -> true
            TxPlan.Role.FALLBACK -> Part.VOCALS !in muDone
            else -> false
        }
        if (pestoNeeded) {
            val voices = tracks.filter { it.part == Part.VOCALS && it.isolated }
            val byPath = runVoiceF0(context, voices.map { it.path }.distinct(), req.accel, progress, report, ledger, voiceCurves)
            for (t in voices) byPath[t.path]?.let { (notes, engine) -> voiceNotes[t] = notes; voiceEngine[t] = engine }
        }
        val voiceDone = voiceNotes.isNotEmpty()
        if (pestoRole == TxPlan.Role.PRIMARY && !voiceDone && tracks.any { it.part == Part.VOCALS } && plan.allows(TxPlan.Kind.BASIC_PITCH, Part.VOCALS))
            ledger.fellBack(Part.VOCALS, TxEngine.PESTO, "Basic Pitch",
                if (tracks.none { it.part == Part.VOCALS && it.isolated }) "PESTO só lê stem isolado" else "PESTO falhou/0 notas")
        if (pestoRole == TxPlan.Role.FALLBACK && Part.VOCALS !in muDone && !voiceDone && tracks.any { it.part == Part.VOCALS })
            ledger.fellBack(Part.VOCALS, TxEngine.PESTO, "Basic Pitch", "PESTO de reserva sem stem isolado/0 notas")

        // 2b–2d) v7.4: Transkun, Basic Pitch e montagem das pistas extraídos do run (método menor no DEX)
        val assembled = assembleParts(context, req, plan, ledger, report, progress, tracks, muDone, muNotes, voiceNotes, voiceEngine,
            voiceDone, adtofOn, vsPcm, work, minFrames, chordPaths, sideForGuitar)
        val parts = assembled.parts
        val bpOut = assembled.bpOut

        // v6.7 (F2): Tempo 1 conferido pela bateria antes de quantizar (o .beatmap do Palco não é alterado)
        // v7.4: + compasso composto por seção (12/8) pelos golpes da bateria, na mesma grade (TxMeterSections)
        grid = finalizeGrid(grid, parts.firstOrNull { it.first == Part.DRUMS }?.second.orEmpty(), report)
        gridJson = grid.json

        // v7.1.9 (A6): a cifra virou uma passada reutilizável. Antes do re-scan de solo ela roda calada (log=false) só para
        // a origem do re-scan bater com a do TxScoreBuilder (acorde antes da 1ª nota); a passada final (log=true) é a de sempre.
        fun chordPass(log: Boolean): Pair<List<String?>?, CifraSync?> {
            // v7.1: Cifra pelo motor escolhido — "Notas transcritas" (piano-roll das notas já transcritas, 0 modelo extra)
            // ou "Basic Pitch" (piano-roll dos stems). O decodificador de acordes (C++) é o mesmo nos dois.
            val chordInput: Pair<FloatArray, Int>? = when {
                plan.chordsByNotes -> {
                    val harmonic = parts.filter { it.first in NoteChords.HARMONIC_PARTS }.flatMap { it.second }
                    if (harmonic.isEmpty()) { if (log) report.add("Cifra: sem notas de guitarra/baixo/teclado transcritas — cifra não gerada."); null }
                    else NoteChords.pianoRoll(harmonic.map { Triple(it.start, it.end, it.key) })
                        .also { if (log) ledger.ran(TxPlan.Kind.CHORDS_FROM_NOTES, Part.CHORDS, "${harmonic.size} notas") }
                        .let { it to NoteChords.frames(it) }
                }
                plan.chordsByBasicPitch -> chordPaths.mapNotNull { bpOut[it] }.takeIf { it.isNotEmpty() }
                    ?.let { outs -> outs.drop(1).fold(outs.first()) { acc, o -> fuseMax(acc, o) } }?.let { it.note to it.frames }
                else -> null
            }
            if (chordInput == null || chordInput.second <= 0 || grid.frames.size < 2) return null to null
            val shiftForChords = if (plan.chordsByNotes) 0.0 else chordShift
            val beatSec = DoubleArray(grid.frames.size) { grid.frames[it] / 48000.0 + shiftForChords }
            val pairs = StudioTranscribeNative.chords(chordInput.first, chordInput.second, beatSec)
            if (pairs.isEmpty()) { if (log) report.add("Cifra: decodificador de acordes indisponível."); return null to null }
            val nb = grid.frames.size
            val roots = IntArray(nb) { pairs.getOrElse(2 * it) { -1 } }
            val quals = IntArray(nb) { pairs.getOrElse(2 * it + 1) { 0 } }
            val raw = List(nb) { i -> if (roots[i] < 0) null else chordName(roots[i], quals[i]) }
            // v6.4: harmonia estabilizada por meio-compasso, cruzando com a fundamental do baixo transcrito
            val vsBeat = DoubleArray(nb) { grid.frames[it] / 48000.0 }
            val bass = parts.firstOrNull { it.first == Part.BASS }?.second.orEmpty().map { Triple(it.start, it.end, it.key) }
            val cb = CifraHarmony.stabilize(roots, quals, CifraHarmony.bassPcPerBeat(vsBeat, bass), maxOf(1, grid.num / 2))
            val flips = { l: List<String?> -> l.zipWithNext().count { (a, b) -> a != b } }
            if (log) report.add("Cifra (${plan.engine(Part.CHORDS)?.label}, pré-filtros): ${cb.filterNotNull().distinct().size} acordes distintos; trocas ${flips(raw)} → ${flips(cb)} " +
                "(meio-compasso + baixo${if (bass.isEmpty()) " ausente" else ""}).")
            val barQ = grid.barQuarters
            val bars = (0 until nb).filter { val q = grid.quarterPos[it] / barQ; kotlin.math.abs(q - Math.round(q)) < 1e-3 }.map { vsBeat[it] }
            val voice = parts.firstOrNull { it.first == Part.VOCALS }?.second.orEmpty().map { it.start to it.end }
            return cb to CifraSync(CifraHarmony.changes(vsBeat, cb), bars, CifraSync.vocalBlocks(voice))
        }

        // v7.1 (Frente 6b): re-scan cirúrgico de solo — MuScriptor de novo SÓ nos compassos marcados, sobre Guitarra + Outros
        var soloFresh: List<TxNote> = emptyList()
        var soloWin: List<Pair<Double, Double>> = emptyList()
        val soloVariant = muUsed
        val gIdx = parts.indexOfFirst { it.first == Part.GUITAR }
        val gTrack = tracks.firstOrNull { it.part == Part.GUITAR && it.isolated }
        if (req.soloBars.isNotEmpty() && plan.allows(TxPlan.Kind.MUSCRIPTOR_SOLO, Part.GUITAR) && Part.GUITAR in muDone &&
            soloVariant != null && gIdx >= 0 && gTrack != null) {
            val dir = File(gTrack.path).parentFile
            val gFile = File(dir, "guitar.f32")
            val oFile = File(dir, "other.f32")
            runCatching {
                check(gFile.isFile && oFile.isFile) { "stems Guitarra/Outros ausentes" }
                val t0 = SystemClock.elapsedRealtime()
                // A6: mesma origem do TxScoreBuilder, inclusive quando a cifra começa antes da 1ª nota
                val q0 = SoloRescan.firstBarQuarter(grid, parts, chordPass(false).first)
                val soloSec = req.soloBars.map { SoloRescan.window(grid, q0, it) }
                val g = readF32(gFile.absolutePath)
                val o = readF32(oFile.absolutePath)
                val fresh = ArrayList<TxNote>()
                StudioMuScriptor(StudioMuScriptorStore.dir(context), soloVariant.prefix, req.accel,
                    ThermalLadder.candidates(Runtime.getRuntime().availableProcessors(), DevicePerformanceProfile.active, StudioThermalMode.active),
                    thermalContext = context).use { mu ->
                    req.soloBars.forEachIndexed { k, bars ->
                        coroutineContext.ensureActive()
                        val (s, e) = SoloRescan.window(grid, q0, bars, marginBars = 1)
                        val a = (s * 22050).toInt().coerceIn(0, g.size)
                        val b = (e * 22050).toInt().coerceIn(a, minOf(g.size, o.size))
                        if (b - a < 22050) return@forEachIndexed
                        val sum = FloatArray(b - a) { g[a + it] + o[a + it] }
                        val audio16 = StudioTranscribeNative.resample(sum, 22050, 16000)
                        val notes = mu.transcribe(audio16, sense = { muSense(context) }, progress = { i, n ->
                            progress(0.92f, "Re-scan de solo ${k + 1}/${req.soloBars.size}: bloco $i de $n")
                        })
                        val off = a / 22050.0
                        for (n in notes) {
                            if (StudioMuScriptor.partOf(n.program, false) != Part.GUITAR || !MuPost.inRange(Part.GUITAR, n.pitch)) continue
                            fresh.add(TxNote(n.start + off, n.end + off, n.pitch, 90))
                        }
                    }
                }
                val before = parts[gIdx].second
                val merged = SoloRescan.merge(before, fresh, soloSec)
                parts[gIdx] = Part.GUITAR to merged
                soloFresh = fresh
                soloWin = soloSec
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                ledger.ran(TxPlan.Kind.MUSCRIPTOR_SOLO, Part.GUITAR, String.format(Locale.US, "%.0f s", secs))
                report.add(String.format(Locale.US, "Re-scan de solo (compassos %s, Guitarra + Outros): %d notas novas nos solos em %.0f s; fora deles nada mudou.",
                    req.soloBars.joinToString { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" },
                    fresh.count { f -> soloSec.any { (x, y) -> f.start >= x && f.start < y } }, secs))
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                report.add("Re-scan de solo não rodou (${e.message ?: e.javaClass.simpleName}) — guitarra original mantida.")
            }
        }

        val (chordBeats, cifraSync) = chordPass(true)
        check(parts.any { it.second.isNotEmpty() } || chordBeats != null) { "Nenhuma nota encontrada. Confira o áudio escolhido." }

        // v7.4: cache bruto + pós-processamento calibrado (mesmo caminho da regeneração instantânea)
        val vocalPath = tracks.firstOrNull { it.part == Part.VOCALS && it.isolated && isVocalStem(it.path) }?.path
        val inputs = TxCalibRun.Inputs(vsPcm, work, grid, gridJson, parts, muDone.size, chordBeats,
            cifraSync, muRun, muParts, movedKeys, soloFresh, soloWin, vocalPath?.let { voiceCurves[it] }, vocalPath)
        val built = TxCalibRun.finish(context, req, inputs, report)
        report.add(String.format(Locale.US, "Grade: %.1f BPM, %d/%d, %d compassos%s · tempo total %.0f s",
            grid.bpm, grid.num, grid.den, built.bars, TxScoreBuilder.barsNote(built.barOffset),
            (SystemClock.elapsedRealtime() - started) / 1000.0))
        // v7.1: avisos de fallback (âmbar) no topo, logo depois dos avisos do MuScriptor; depois o bloco "Motores executados"
        val topEnd = report.indexOfFirst { TxAlert.parse(it).first == null }.let { if (it < 0) report.size else it }
        val fb = ledger.fallbacks.map { TxAlert.tag(MuBudget.Alert.AMBER, it) }
        inputs.finalChordNotes?.let { ledger.retag(TxPlan.Kind.CHORDS_FROM_NOTES, Part.CHORDS, "$it notas (pistas finais)") }
        report.addAll(topEnd, fb + ledger.reportBlock())
        Outcome(built.score, built.barOffset, built.cifra, report, gridJson, inputs.cifraSyncOut ?: cifraSync)
    }

    /** [path44]: mono 44,1 kHz em banda cheia (só bateria, entrada do ADTOF). v7.4: fora do `run` (usado por [assembleParts]). */
    /** [path44] = onde o ADTOF detecta; [vel44] = de onde sai a velocity (null = o próprio [path44]). */
    private class Track(
        val part: Part, val path: String, val shiftSec: Double, val isolated: Boolean, val path44: String? = null,
        val vel44: String? = null,
        /** V7.5 (S25 F6): 2º áudio só para o transiente dos pratos (VS completo); null = só [path44]. */
        val alt44: String? = null
    )

    private class Assembled(val parts: ArrayList<Pair<Part, List<TxNote>>>, val bpOut: HashMap<String, BpOut>)

    /** v7.4: Transkun, Basic Pitch e as pistas na ordem final — mesma lógica da v7.3, fora do `run` (DEX). */
    private suspend fun assembleParts(
        context: Context, req: Request, plan: TxPlan, ledger: TxPlan.Ledger, report: MutableList<String>,
        progress: (Float, String) -> Unit, tracks: List<Track>, muDone: Set<Part>, muNotes: Map<Part, List<TxNote>>,
        voiceNotes: Map<Track, FloatArray>, voiceEngine: Map<Track, String>, voiceDone: Boolean, adtofOn: Boolean,
        vsPcm: String?, work: File, minFrames: Int, chordPaths: List<String>, sideForGuitar: String?
    ): Assembled {
        // 2b) Teclado pelo Transkun V2 (piano) — antes do Basic Pitch, que só entra se ele falhar
        val keysByTranskun = runTranskun(context, req, plan, ledger, report, progress, tracks)
        // 2c) Basic Pitch: só nas pistas em que ele é o motor (ou o fallback declarado e o principal falhou)
        val bpRun = runBpEngines(context, req, plan, ledger, report, progress, tracks, muDone, voiceDone, keysByTranskun != null,
            work, chordPaths, sideForGuitar)
        val bpOut = bpRun.bpOut

        progress(0.92f, "Montando partitura na grade do .beatmap…")
        val parts = ArrayList<Pair<Part, List<TxNote>>>()
        for (p in muDone) {
            val ns = muNotes[p].orEmpty().sortedBy { it.start }
            parts.add(p to ns)
            report.add("${p.label} (MuScriptor): ${ns.size} ${if (p == Part.DRUMS) "golpes" else "notas"}")
        }
        for (t in tracks.sortedBy { Part.INSTRUMENTS.indexOf(it.part) }) {
            coroutineContext.ensureActive()
            if (t.part in muDone) continue
            if (t.part == Part.DRUMS) {
                parts.add(Part.DRUMS to drumPart(context, req, plan, ledger, report, progress, t, adtofOn))
                continue
            }
            // v6.5: Teclado pelo Transkun V2 (piano) — já rodou antes do Basic Pitch (v7.1)
            if (t.part == Part.KEYS && keysByTranskun != null) {
                parts.add(Part.KEYS to keysByTranskun)
                report.add("Teclado (Transkun V2): ${keysByTranskun.size} notas.")
                continue
            }
            val pitched = voiceNotes[t]
            if (pitched != null) {
                val notes = ArrayList<TxNote>(pitched.size / 4)
                var k = 0
                while (k + 3 < pitched.size) {
                    notes.add(TxNote(pitched[k] - t.shiftSec, pitched[k + 1] - t.shiftSec, pitched[k + 2].toInt(),
                        (50 + pitched[k + 3] * 70f).roundToInt().coerceIn(1, 127)))
                    k += 4
                }
                parts.add(t.part to notes)
                report.add("${t.part.label} (${voiceEngine[t] ?: "PESTO"}): ${notes.size} notas")
                continue
            }
            val notes = bpPart(t, bpRun, req, vsPcm, work, minFrames, report) ?: continue
            parts.add(t.part to notes)
            report.add("${t.part.label}: ${notes.size} notas")
        }
        return Assembled(parts, bpOut)
    }

    /** v7.4 (DEX): Transkun V2 no teclado (null = não é o motor ou falhou). */
    private suspend fun runTranskun(
        context: Context, req: Request, plan: TxPlan, ledger: TxPlan.Ledger, report: MutableList<String>,
        progress: (Float, String) -> Unit, tracks: List<Track>
    ): List<TxNote>? {
        var keysByTranskun: List<TxNote>? = null
        val keysTrack = tracks.firstOrNull { it.part == Part.KEYS }
        if (keysTrack != null && plan.roleOf(TxPlan.Kind.TRANSKUN, Part.KEYS) == TxPlan.Role.PRIMARY) {
            val t0 = SystemClock.elapsedRealtime()
            val tk = runCatching {
                StudioTranskun.transcribe(context, req.accel, keysTrack.path) { f -> progress(0.67f, "Piano (Transkun V2): ${(100 * f).roundToInt()}%") }
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                report.add("Transkun indisponível (${e.message ?: e.javaClass.simpleName}).")
            }.getOrNull()
            ledger.ran(TxPlan.Kind.TRANSKUN, Part.KEYS, if (tk == null) "falhou" else String.format(Locale.US, "%.0f s", (SystemClock.elapsedRealtime() - t0) / 1000.0))
            if (tk != null) {
                keysByTranskun = tk.map { TxNote(it.start - keysTrack.shiftSec, it.end - keysTrack.shiftSec, it.pitch, 80) }
            } else ledger.fellBack(Part.KEYS, TxEngine.TRANSKUN, "Basic Pitch", "Transkun falhou")
        }

        return keysByTranskun
    }

    private class BpRun(val bpOut: HashMap<String, BpOut>, val bpPathOf: HashMap<Track, String>, val guitarSide: String?)

    /** v7.4 (DEX): HPSS + Basic Pitch nas pistas/acordes que usam ele. */
    private suspend fun runBpEngines(
        context: Context, req: Request, plan: TxPlan, ledger: TxPlan.Ledger, report: MutableList<String>,
        progress: (Float, String) -> Unit, tracks: List<Track>, muDone: Set<Part>, voiceDone: Boolean, keysDone: Boolean,
        work: File, chordPaths: List<String>, sideForGuitar: String?
    ): BpRun {
        val bpParts = plan.basicPitchParts(tracks.map { it.part }, muDone, voiceDone, keysDone)
        val bpPathOf = HashMap<Track, String>()
        for (part in plan.hpssParts(bpParts) { p -> tracks.any { it.part == p && it.isolated } }) {
            val t = tracks.first { it.part == part && it.isolated }
            coroutineContext.ensureActive()
            val out = TxDerived.harm(work, t.path)
            if (TxDerived.ensure(out) { StudioTranscribeNative.hpss(t.path, it) }) {
                bpPathOf[t] = out.absolutePath
                ledger.ran(TxPlan.Kind.HPSS, part)
            }
        }
        if (bpPathOf.isNotEmpty()) report.add("HPSS: parte harmônica de ${bpPathOf.keys.joinToString { it.part.label }} antes do Basic Pitch.")
        val needBp = LinkedHashSet<String>()
        for (t in tracks) if (t.part in bpParts) needBp.add(bpPathOf[t] ?: t.path)
        if (plan.chordsByBasicPitch) needBp.addAll(chordPaths)
        val guitarSide = sideForGuitar?.takeIf { plan.guitarSideForBp(bpParts) }
        if (guitarSide != null) needBp.add(guitarSide)
        val bpOut = HashMap<String, BpOut>()
        if (needBp.isNotEmpty()) {
            val t0 = SystemClock.elapsedRealtime()
            StudioOnnx.open(StudioOnnx.basicPitchBytes(context), null, req.accel).use { s ->
                needBp.forEachIndexed { i, path ->
                    coroutineContext.ensureActive()
                    val audio = readF32(path)
                    bpOut[path] = runBasicPitch(s.session, audio) { done, total ->
                        progress(0.68f + 0.22f * (i + done.toFloat() / total) / needBp.size,
                            "Basic Pitch: faixa ${i + 1} de ${needBp.size} (${100 * done / total}%)")
                    }
                }
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                report.add(String.format(Locale.US, "Basic Pitch: %d faixa(s) em %.1f s · %s", needBp.size, secs, s.accelerator))
                for (p in bpParts) ledger.ran(TxPlan.Kind.BASIC_PITCH, p)
                if (plan.chordsByBasicPitch && chordPaths.isNotEmpty())
                    ledger.ran(TxPlan.Kind.BASIC_PITCH, Part.CHORDS, "${chordPaths.size} stem(s) de acordes")
            }
        }

        return BpRun(bpOut, bpPathOf, guitarSide)
    }

    /** v7.4 (DEX): bateria pelo ADTOF (velocity real) ou pelo detector por energia. */
    private suspend fun drumPart(
        context: Context, req: Request, plan: TxPlan, ledger: TxPlan.Ledger, report: MutableList<String>,
        progress: (Float, String) -> Unit, t: Track, adtofOn: Boolean
    ): List<TxNote> {
        var neural = false
        val cymbalOn = CymbalFilterPrefs.isOn(context)
        val raw = t.path44?.takeIf { adtofOn && File(it).isFile }?.let { p44 ->
            val t0 = SystemClock.elapsedRealtime()
            runCatching {
                StudioOnnx.open(null, StudioModelStore.file(context, StudioModelStore.Pack.ADTOF).absolutePath, req.accel).use { s ->
                    StudioDrumNet.transcribeDetailed(s.session, p44) { f -> progress(0.9f + 0.02f * f, "Bateria neural (ADTOF): ${(100 * f).roundToInt()}%") }
                        ?.let { d -> calibratedCymbals(d, p44, t.alt44 ?: t.vel44?.takeIf { it != p44 }, cymbalOn, report) }
                        ?.also { report.add(String.format(Locale.US, "Bateria neural ADTOF em %.1f s · %s",
                            (SystemClock.elapsedRealtime() - t0) / 1000.0, s.accelerator)) }
                }
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                report.add("Bateria neural indisponível (${e.message ?: e.javaClass.simpleName}) — detector por energia.")
            }.getOrNull()
        }?.also { neural = true }
            ?: run {
                // v7.1: detector por energia só como motor escolhido ou como fallback declarado (ADTOF falhou)
                if (adtofOn) ledger.fellBack(Part.DRUMS, TxEngine.ADTOF, "detector por energia", "ADTOF falhou/0 golpes")
                if (!plan.allows(TxPlan.Kind.ENERGY_DRUMS, Part.DRUMS)) return@run FloatArray(0)
                StudioTranscribeNative.drums(t.path, t.isolated, 1f).also {
                    ledger.ran(TxPlan.Kind.ENERGY_DRUMS, Part.DRUMS)
                }
            }
        if (neural) ledger.ran(TxPlan.Kind.ADTOF, Part.DRUMS)
        // v6.3: velocity real (45–127) pelo pico RMS do áudio da bateria em volta de cada golpe (ADTOF)
        val n3 = raw.size / 3
        val realVel = if (neural && n3 > 0) (t.vel44 ?: t.path44)?.let { p44 ->
            StudioTranscribeNative.drumVelocities(p44, FloatArray(n3) { raw[it * 3] }, IntArray(n3) { raw[it * 3 + 1].toInt() })
        }?.takeIf { it.size == n3 } else null
        val hits = ArrayList<TxNote>(n3)
        for (k in 0 until n3) {
            val start = raw[k * 3] - t.shiftSec
            // V7.5: pratos calibrados levam a velocity da ativação (55–127); o resto, o pico RMS real
            val vel = if (neural && cymbalOn && CymbalCalib.isCymbal(raw[k * 3 + 1].toInt())) CymbalCalib.velocity(raw[k * 3 + 2])
                else realVel?.get(k) ?: (30 + raw[k * 3 + 2] * 97f).roundToInt().coerceIn(1, 127)
            hits.add(TxNote(start, start + 0.1, raw[k * 3 + 1].toInt(), vel))
        }
        if (realVel != null) report.add("Bateria: velocity pelo pico RMS de cada golpe (${realVel.minOrNull()}–${realVel.maxOrNull()}).")
        report.add("Bateria${if (neural) " (ADTOF)" else ""}: ${hits.size} golpes (bumbo ${hits.count { it.key == 36 }}, " +
            "caixa ${hits.count { it.key == 38 }}, tons ${hits.count { it.key == 47 }}, chimbal ${hits.count { it.key == 42 }}, " +
            "prato ${hits.count { it.key == 49 || it.key == 57 }}, ride ${hits.count { it.key == 51 }})")
        return hits
    }

    /** V7.5: pratos do ADTOF pelas 4 etapas do [CymbalCalib] (só no Estúdio; a grade do Palco usa o pico em C++). */
    private fun calibratedCymbals(
        d: StudioDrumNet.Detailed, p44: String, alt44: String?, on: Boolean, report: MutableList<String>
    ): FloatArray {
        // V7.5: "Filtro Pratos: OFF" no Estúdio = pico do modelo, como antes
        if (!on) {
            report.add(CymbalCalib.standardReport(d.triples))
            return d.triples
        }
        val r = CymbalCalib.refine(d.triples, d.act, d.frames, CymbalCalib.mapAudio(p44), 44100, alt44?.let { CymbalCalib.mapAudio(it) })
        report.add(CymbalCalib.report(r))
        return r.triples
    }

    /** v7.4 (DEX): notas do Basic Pitch de uma pista + re-articulação e portões de vazamento/dominância (null = sem saída). */
    private fun bpPart(t: Track, bpRun: BpRun, req: Request, vsPcm: String?, work: File, minFrames: Int, report: MutableList<String>): List<TxNote>? {
        val bpOut = bpRun.bpOut
        val guitarSide = bpRun.guitarSide
        var bp = bpOut[bpRun.bpPathOf[t] ?: t.path] ?: return null
        if (t.part == Part.GUITAR && guitarSide != null) bpOut[guitarSide]?.let { bp = fuseMax(bp, it) }
        var notes = notesFrom(bp, t.part, req.source, minFrames, t.shiftSec)
        // Re-articulação só onde a bancada mostrou ganho (guitarra/teclado); no baixo ela piorou a fidelidade
        if (t.isolated && t.part in setOf(Part.GUITAR, Part.KEYS)) {
            notes = splitAtOnsets(notes, StudioTranscribeNative.onsets(t.path, 2.0f), t.shiftSec)
        }
        // v6.1: portão de vazamento na guitarra separada pela IA — trecho em que o stem soa < 10% do VS completo
        // é resto do separador (Spring Yard Zone, sem guitarra: 271 → 110 notas; Kiss: F1 0,266 → 0,264)
        if (t.part == Part.GUITAR && t.isolated && t.shiftSec == 0.0 && vsPcm != null && notes.isNotEmpty()) {
            val vs22 = TxDerived.vs22(work, vsPcm)
            if (TxDerived.ensure(vs22) { StudioTranscribeNative.pcmToMono22k(vsPcm, 2, it) }) {
                val se = FloatArray(notes.size * 2) { if (it % 2 == 0) notes[it / 2].start.toFloat() else notes[it / 2].end.toFloat() }
                val keep = StudioTranscribeNative.leakGate(t.path, vs22.absolutePath, 22050, se, 0.1f)
                val before = notes.size
                notes = notes.filterIndexed { i, _ -> keep.getOrElse(i) { true } }
                if (notes.size < before) report.add("${t.part.label}: ${before - notes.size} notas de vazamento removidas.")
            }
            // v6.2: trecho em que teclado + outros soam ≥ 1,5 × a guitarra (sintetizador no stem de guitarra) →
            // a nota é do teclado (Spring Yard Zone, sem guitarra: 271 → 79 notas falsas; Kiss inalterado)
            val gate = if (notes.isNotEmpty()) keysGateFiles(File(t.path), report) else null
            if (gate != null) {
                val (piano, other) = gate
                val se = FloatArray(notes.size * 2) { if (it % 2 == 0) notes[it / 2].start.toFloat() else notes[it / 2].end.toFloat() }
                val keep = StudioTranscribeNative.dominanceGate(t.path, piano.absolutePath, other.absolutePath, 22050, se, 1f / 1.5f)
                val before = notes.size
                notes = notes.filterIndexed { i, _ -> keep.getOrElse(i) { true } }
                if (notes.size < before) report.add("${t.part.label}: ${before - notes.size} notas silenciadas onde o teclado domina.")
            }
        }
        return notes
    }

    /**
     * 1c) Grade rítmica: `.beatmap` do Setlist × grade neural (Beat This!), escolhida pelos ataques reais.
     * v7.4: a grade neural sai refinada (StudioBeatRefine) e vence também quando o `.beatmap` encaixa muito pior
     * (erro < 60%) mesmo sem "estável" — Nothing Ever Dies travava em 142,9 BPM fixo com a música a 146,0.
     */
    private suspend fun chooseGrid(
        context: Context, req: Request, plan: TxPlan, ledger: TxPlan.Ledger, report: MutableList<String>,
        progress: (Float, String) -> Unit, vsPcm: String?, work: File, tracks: List<Track>, current: TxGrid
    ): TxGrid {
        var grid = current
        // v7.6.5: grade validada no Palco (unificada Beat This! + ADTOF ou revisão manual) = grade da partitura. Antes o
        // Estúdio refazia o Beat This! sozinho e trocava por ela (Abandoned: intro rubato sem bateria virou compassos a
        // 151,9 / 214,3 / 266,7 BPM fora do áudio). Partitura, cursor, synth e Palco passam a usar a MESMA grade.
        // v7.6.8: também o cache da grade unificada do Palco para este VS (o mapa salvo da faixa pode não ser o unificado)
        val palco = TxGridSource.palcoGrid(req.beatMapJson, grid.fallback, vsPcm?.let { StageGridUnifier.cached(it) })
        if (palco != null) {
            report.add(TxGridSource.REPORT)
            if (plan.allows(TxPlan.Kind.BEAT_THIS, null)) ledger.ran(TxPlan.Kind.BEAT_THIS, null, "grade do Palco reaproveitada")
            return if (palco == req.beatMapJson) grid else TxGrid.from(palco)
        }
        if (plan.allows(TxPlan.Kind.BEAT_THIS, null) && vsPcm != null) {
            progress(0.66f, "Grade neural (Beat This!): procurando batidas e Tempo 1…")
            // v7.6.8: centro/lados da grade carimbados pelo VS (antes "mid.f32" só era gerado se não existisse: o Beat This!
            // podia ler o áudio de outra execução/VS)
            val mid = TxDerived.gridMid(work, vsPcm)
            val side = TxDerived.gridSide(work, vsPcm)
            TxDerived.ensure(mid) { m -> StudioTranscribeNative.midSide(vsPcm, 2, m, side.absolutePath) }
            TxDerived.prune(side)
            val neural = runCatching {
                StudioOnnx.open(null, StudioModelStore.file(context, StudioModelStore.Pack.BEAT_THIS).absolutePath, req.accel).use { s ->
                    StudioBeatGrid.detect(s.session, mid.absolutePath, grid.bpm.takeIf { !grid.fallback && it > 0.0 })
                }
            }.onFailure { e -> if (e is kotlinx.coroutines.CancellationException) throw e }.getOrNull()
            ledger.ran(TxPlan.Kind.BEAT_THIS, null, if (neural == null) "falhou — grade do .beatmap mantida" else "")
            // v6.3: trava de oitava (±15% do .beatmap): meio-tempo/dobro corrigidos; outra razão = grade rejeitada
            neural?.octave?.let { o ->
                if (o.fold != BpmOctaveLock.Fold.SAME) report.add(String.format(Locale.US,
                    "Trava de oitava do BPM: Beat This! × .beatmap = %.2f → %s.", o.ratio, o.fold.label))
            }
            if (neural != null && neural.octave?.fold != BpmOctaveLock.Fold.REJECTED) {
                val drumsTrack = tracks.firstOrNull { it.part == Part.DRUMS }
                val onsetPath = drumsTrack?.path ?: mid.absolutePath
                val raw = StudioTranscribeNative.drums(onsetPath, drumsTrack != null, 1f)
                ledger.ran(TxPlan.Kind.GRID_ONSETS, null)
                val shift = drumsTrack?.shiftSec ?: 0.0
                val onsets = DoubleArray(raw.size / 3) { raw[it * 3] - shift }
                val errMap = StudioBeatGrid.fitError(onsets, DoubleArray(grid.frames.size) { grid.frames[it] / 48000.0 })
                val errNeural = StudioBeatGrid.fitError(onsets, neural.beatSec)
                // v7.5.1: o encaixe não vê batidas perdidas; a contagem de batidas contra a grade neural vê
                val drift = StudioBeatRefine.beatCountDrift(neural.beatSec, DoubleArray(grid.frames.size) { grid.frames[it] / 48000.0 }, onsets)
                val useNeural = StudioBeatRefine.chooseNeural(neural.stable, grid.fallback, errNeural, errMap, drift)
                report.add(String.format(Locale.US,
                    "Grade: .beatmap erro %.3f × Beat This! %.3f (%.1f BPM, %d/4, estável=%s; 0,25 = aleatório; contagem do " +
                        ".beatmap %.1f batida(s) fora) → %s",
                    errMap, errNeural, neural.bpm, neural.meter, if (neural.stable) "sim" else "não", drift,
                    if (useNeural) "grade neural" else ".beatmap"))
                if (neural.filled > 0 || neural.dropped > 0) report.add("Grade neural refinada: ${neural.filled} batidas refeitas no pulso " +
                    "dominante (fase contínua) no lugar de ${neural.dropped} de outro nível métrico.")
                if (useNeural) {
                    // v7.6.8: introdução sem bateria (rubato) recebe a régua estável do groove, projetada para trás
                    grid = TxGrid.from(TxGridSource.neuralJson(neural.json, neural.stable, onsets.takeIf { drumsTrack != null }, report))
                }
            }
        }
        return grid
    }

    /** v6.7 (F2) Tempo 1 pela bateria + v7.4 seções em 12/8 — fora do run (DEX). */
    internal fun finalizeGrid(grid: TxGrid, drums: List<TxNote>, report: MutableList<String>): TxGrid {
        // v7.6.5: na grade do Palco o Tempo 1 já veio da bateria (DrumAnchor) — não move de novo (Palco = partitura)
        val (phased, phaseShift) = if (TxGridSource.lockToPalco(grid.json, grid.fallback)) grid to 0 else BarPhase.align(grid, drums)
        if (phaseShift != 0) {
            report.add("Compasso: Tempo 1 movido ${if (phaseShift > 0) "+" else ""}$phaseShift tempo pela bateria " +
                "(caixa nos tempos 1 e 3 da grade do .beatmap).")
        }
        return TxMeterSections.apply(phased, drums, report)
    }

    /** v7.4: resultado da passada do MuScriptor (notas por pista da v7.3 + tokens por bloco para o cache bruto). */
    internal class MuRun(val notes: HashMap<Part, MutableList<TxNote>>, val voiceFound: Boolean,
                         val used: StudioMuScriptorStore.Variant?, val chunks: List<TxRaw.Chunk>,
                         /** V7.5 (S25): trocas de pista do rótulo pelo stem HD (vão para o cache bruto). */
                         val relabel: Map<Long, Int> = emptyMap())

    /** v6.2/v7.4: MuScriptor no VS completo — extraído do `run` (método menor no DEX), mesma lógica da v7.3. */
    /** v7.6.8 (A): stems do Estúdio HD válidos para este VS (rótulo das notas do MuScriptor) ou null. */
    private fun muStems(context: Context, req: Request, vsPcm: String, report: MutableList<String>): MuRelabel.Stems? {
        if (!cachedNeuralStems(context, req.songId, StudioModelStore.Pack.HD, vsPcm)) return null
        return runCatching { MuRelabel.Stems.open(StemCache.dir(context, req.songId, StudioModelStore.Pack.HD)) }
            .onFailure { report.add("MuScriptor: stems HD ilegíveis — rótulos do modelo mantidos.") }.getOrNull()
    }

    private suspend fun runMuScriptor(
        context: Context, req: Request, muParts: Set<Part>, vsPcm: String?, work: File,
        report: MutableList<String>, ledger: TxPlan.Ledger, progress: (Float, String) -> Unit
    ): MuRun {
        val muNotes = HashMap<Part, MutableList<TxNote>>()
        val chunks = ArrayList<TxRaw.Chunk>()
        var voiceFound = false
        val relabel = HashMap<Long, Int>()
        var muUsed: StudioMuScriptorStore.Variant? = null
        if (muParts.isNotEmpty()) {
            val variant = StudioMuScriptorStore.resolve(context, req.muVariant, DevicePerformanceProfile.active)
            if (variant == null || vsPcm == null) {
                report.add("MuScriptor indisponível (${if (variant == null) "pacote não baixado" else "VS ausente"}) — motores embutidos.")
            } else {
                // V6.8: nenhuma sessão ONNX (HTDemucs, PESTO, Beat This!) pode seguir aberta quando o MuScriptor abre
                if (StudioOnnx.openSessions > 0) report.add("Aviso: ${StudioOnnx.openSessions} sessão(ões) ONNX ainda abertas antes do MuScriptor.")
                val vs22 = TxDerived.vs22(work, vsPcm)
                val audio16 = runCatching {
                    check(TxDerived.ensure(vs22) { StudioTranscribeNative.pcmToMono22k(vsPcm, 2, it) }) { "VS ilegível" }
                    StudioTranscribeNative.resample(readF32(vs22.absolutePath), 22050, 16000)
                }.getOrElse { e -> report.add("MuScriptor: ${e.message ?: "VS ilegível"} — motores embutidos."); null }
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val installedMu = StudioMuScriptorStore.installed(context)
                val chain = MuBudget.chain(variant, installedMu)
                MuBudget.missingSmallWarning(variant, installedMu)?.let { report.add(it) }
                val cores = Runtime.getRuntime().availableProcessors()
                val stems = muStems(context, req, vsPcm, report)
                // V6.8/v7.6.6: escolhida → medium → small → Basic Pitch; cada degrau só abre com RAM livre ≥ pesos ×2 + KV + folga do Android
                val used = if (audio16 == null) null else StudioMemoryPressure.watching(context) { MuBudget.runChain(chain,
                    mem = { muMem(am) },
                    log = { report.add(it) }
                ) { v ->
                    muNotes.clear()
                    chunks.clear()
                    val t0 = SystemClock.elapsedRealtime()
                    StudioMuScriptor(StudioMuScriptorStore.dir(context), v.prefix, req.accel,
                        ThermalLadder.candidates(cores, DevicePerformanceProfile.active, StudioThermalMode.active),
                        thermalContext = context, memAvail = { runCatching { muMem(am).avail }.getOrNull() },
                        memFloorBytes = StudioMemoryPressure.floorBytes(MuBudget.kvPeakBytes(v))).use { mu ->
                        // v7.6.6: sem corte preventivo (o da v7.6.5 perdia baixo/guitarra/voz que entram depois da metade)
                        val notes = mu.transcribe(audio16, sense = { muSense(context) }, progress = { i, n ->
                            progress(0.4f + 0.5f * i / n, "${v.label}: bloco $i de $n")
                        }, onChunk = { seek, next, toks -> chunks.add(TxRaw.Chunk(seek, next, toks)) })
                        val hasVoice = notes.any { it.program in 52..54 }
                        voiceFound = hasVoice
                        // v6.3: filtro estrito por pista (programa GM do grupo certo E altura na extensão dela);
                        // v7.6.8 (A): com stems HD, rótulo pelo stem que soa (fundamental + 2º harmônico, dominância 1,3×)
                        val tr = SystemClock.elapsedRealtime()
                        val assigned = MuRelabel.assign(notes, hasVoice, muParts, stems)
                        mu.timing.relabelMs = SystemClock.elapsedRealtime() - tr
                        muNotes.putAll(assigned.notes)
                        relabel.putAll(assigned.relabel)
                        val outOfRange = assigned.outOfRange
                        report.add(String.format(Locale.US, "%s em %.0f s · %s · %d notas (%s)", v.label,
                            (SystemClock.elapsedRealtime() - t0) / 1000.0, mu.accelerator, notes.size,
                            muParts.joinToString { "${it.label} ${muNotes[it]?.size ?: 0}" }))
                        report.add(MuPost.programSummary(notes))
                        assigned.report()?.let { report.add(it) }
                        report.addAll(mu.runNotes)
                        report.add("MuScriptor: " + mu.timing.outsideLine((SystemClock.elapsedRealtime() - t0)))
                        report.add(String.format(Locale.US, "MuScriptor: cache KV nativo, pico %.0f MB (fora do heap Java).",
                            mu.kvPeakBytes / 1_048_576.0))
                        if (mu.skippedBlocks > 0) report.add("MuScriptor: ${mu.skippedBlocks} bloco(s) de 5 s em silêncio (< −45 dB) pulados.")
                        if (outOfRange > 0) report.add("MuScriptor: $outOfRange notas fora da extensão da pista descartadas.")
                        // v6.5: a 2ª passada da v6.4 (MuScriptor só no stem de guitarra) foi REMOVIDA. Contra o gabarito do Kiss
                        // ela derrubou a guitarra de F1 0,852 (VS completo) para 0,307 — ritmo 0,951 → 0,493, a guitarra saía do
                        // tempo das outras pistas — e custava 1,6× o tempo do VS. Guitarra volta a vir do VS completo, como na v6.3.
                    }
                } }
                if (StudioMemoryPressure.events.isNotEmpty()) { report.addAll(StudioMemoryPressure.events); StudioMemoryPressure.events.clear() }
                muUsed = used
                if (used == null) { muNotes.clear(); chunks.clear() }
                else for (p in muParts) ledger.ran(TxPlan.Kind.MUSCRIPTOR, p, used.label)
                when (MuBudget.alert(variant, used)) {
                    MuBudget.Alert.AMBER -> report.add(0, TxAlert.tag(MuBudget.Alert.AMBER,
                        "${variant.label} não coube/falhou neste aparelho — a transcrição usou o ${used!!.label}."))
                    MuBudget.Alert.RED -> report.add(0, TxAlert.tag(MuBudget.Alert.RED,
                        "MuScriptor não rodou (${chain.joinToString(" → ") { it.label }}): as pistas vieram do Basic Pitch " +
                            "(motores embutidos), com bem menos precisão. Veja os motivos abaixo."))
                    null -> Unit
                }
            }
        }

        if (muUsed == null) relabel.clear()
        return MuRun(muNotes, voiceFound, muUsed, chunks, relabel)
    }

    /** v7.3: a pista é o stem de VOZ isolado do separador (não a melodia instrumental lida do stem Outros). */
    fun isVocalStem(path: String): Boolean = File(path).name.startsWith("vocals")

    /**
     * v7.3 — Voz/melodia por f0 neural, fora do `run` (método menor no DEX). Stem de voz isolado: RMVPE Pro quando
     * instalado, senão PESTO calibrado (passa-banda + anti-oitava). Melodia instrumental: PESTO como antes.
     * Devolve, por stem (caminho 22,05 kHz mono), as quádruplas de notas e o nome do motor que as escreveu.
     */
    private suspend fun runVoiceF0(
        context: Context,
        voices: List<String>,
        accel: StudioAccel,
        progress: (Float, String) -> Unit,
        report: MutableList<String>,
        ledger: TxPlan.Ledger,
        /** v7.4: curva f0 (cents) de cada stem de VOZ isolado, para a expressão (bends/vibrato) do pós-processamento. */
        curves: MutableMap<String, FloatArray> = HashMap()
    ): Map<String, Pair<FloatArray, String>> {
        val out = HashMap<String, Pair<FloatArray, String>>()
        if (voices.isEmpty()) return out
        val rmvpeOn = StudioModelStore.isInstalled(context, StudioModelStore.Pack.RMVPE)
        val (byRmvpe, byPesto) = voices.partition { rmvpeOn && isVocalStem(it) }
        if (byRmvpe.isNotEmpty()) runCatching {
            val t0 = SystemClock.elapsedRealtime()
            StudioOnnx.open(null, StudioModelStore.file(context, StudioModelStore.Pack.RMVPE).absolutePath, accel).use { s ->
                for (v in byRmvpe) {
                    coroutineContext.ensureActive()
                    RmvpeVocalExtractor.transcribeVoice(s.session, v, { f -> progress(0.66f + 0.02f * f, "Voz neural (RMVPE Pro): ${(100 * f).roundToInt()}%") },
                        { c -> curves[v] = c })
                        ?.takeIf { it.isNotEmpty() }?.let { out[v] = it to "RMVPE Pro" }
                }
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                report.add(String.format(Locale.US, "Voz neural RMVPE Pro em %.1f s · %s", secs, s.accelerator))
                ledger.ran(TxPlan.Kind.PESTO, Part.VOCALS, String.format(Locale.US, "%.1f s", secs), engine = "RMVPE Pro")
            }
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            report.add("RMVPE Pro indisponível (${e.message ?: e.javaClass.simpleName}) — voz pelo PESTO.")
        }
        val pending = byPesto + byRmvpe.filter { it !in out }
        if (pending.isEmpty() || !StudioModelStore.isInstalled(context, StudioModelStore.Pack.PESTO)) return out
        runCatching {
            val t0 = SystemClock.elapsedRealtime()
            StudioOnnx.open(null, StudioModelStore.file(context, StudioModelStore.Pack.PESTO).absolutePath, accel).use { s ->
                for (v in pending) {
                    coroutineContext.ensureActive()
                    val vocal = isVocalStem(v)
                    StudioPitchNet.transcribeVoice(s.session, v, vocal, { f -> progress(0.66f + 0.02f * f, "Voz neural (PESTO): ${(100 * f).roundToInt()}%") },
                        { c -> if (vocal) { curves[v] = c } })
                        ?.let { out[v] = it to if (vocal) "PESTO calibrado" else "PESTO" }
                }
                val secs = (SystemClock.elapsedRealtime() - t0) / 1000.0
                report.add(String.format(Locale.US, "Voz neural PESTO em %.1f s · %s", secs, s.accelerator))
                ledger.ran(TxPlan.Kind.PESTO, Part.VOCALS, String.format(Locale.US, "%.1f s", secs))
            }
        }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            report.add("Voz neural indisponível (${e.message ?: e.javaClass.simpleName}).")
        }
        return out
    }

    private fun stemLabel(name: String): String = when (name) {
        "drums" -> "Bateria"
        "bass" -> "Baixo"
        "vocals" -> "Voz"
        "guitar" -> "Guitarra"
        "piano" -> "Piano/Teclado"
        else -> "Outros"
    }

    private val ROOTS = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    fun chordName(root: Int, quality: Int): String = ROOTS[root.coerceIn(0, 11)] + when (quality) {
        0 -> "5"
        2 -> "m"
        else -> ""
    }

    private fun writePcm(file: File, pcm: ShortArray) {
        FileOutputStream(file).channel.use { ch ->
            val buf = ByteBuffer.allocateDirect(1 shl 20).order(ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < pcm.size) {
                buf.clear()
                val n = minOf(pcm.size - i, buf.capacity() / 2)
                buf.asShortBuffer().put(pcm, i, n)
                buf.limit(n * 2)
                while (buf.hasRemaining()) ch.write(buf)
                i += n
            }
        }
    }

    /**
     * V7.5 (S25 G2): arquivos do portão "onde o teclado domina" (piano + other ao lado do stem de guitarra), ou null
     * quando o stem de PIANO está vazio. Em 21/12 o piano a −76 dBFS foi "ignorado" e mesmo assim o portão cortou 52 notas
     * de guitarra — quem dominava era o "other" (piano + other somados no portão nativo). Com o piano vazio não há
     * teclado para levar a nota: o portão sai e o relatório diz por quê (uma vez por transcrição).
     */
    private fun keysGateFiles(guitarStem: File, report: MutableList<String>): Pair<File, File>? {
        val piano = File(guitarStem.parentFile, "piano.f32")
        val other = File(guitarStem.parentFile, "other.f32")
        if (!piano.isFile || !other.isFile) return null
        val pr = rmsOf(piano.absolutePath)
        if (KeysGate.pianoActive(pr, rmsOf(guitarStem.absolutePath))) return piano to other
        KeysGate.reportOff(pr, report)
        return null
    }

    private val rmsMemo = java.util.concurrent.ConcurrentHashMap<String, Double>()

    private fun rmsOf(path: String): Double {
        val f = File(path)
        val key = "$path|${f.length()}|${f.lastModified()}"
        rmsMemo[key]?.let { return it }
        return rmsOfUncached(path).also { if (rmsMemo.size > 64) rmsMemo.clear(); rmsMemo[key] = it }
    }

    private fun rmsOfUncached(path: String): Double {
        val x = runCatching { readF32(path) }.getOrNull() ?: return 0.0
        if (x.isEmpty()) return 0.0
        var sum = 0.0
        for (v in x) sum += v.toDouble() * v
        return kotlin.math.sqrt(sum / x.size)
    }

    internal fun readF32Public(path: String): FloatArray = readF32(path)

    private fun readF32(path: String): FloatArray {
        RandomAccessFile(path, "r").use { raf ->
            val ch = raf.channel
            val map = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size()).order(ByteOrder.LITTLE_ENDIAN)
            val out = FloatArray((ch.size() / 4).toInt())
            map.asFloatBuffer().get(out)
            return out
        }
    }
}

/** Grade musical do `.beatmap` v5: frame real (48 kHz) de cada batida e posição em semínimas (0 = Tempo 1). */
class TxGrid(
    val frames: DoubleArray,
    val quarterPos: DoubleArray,
    val barQuarters: Double,
    val bpm: Double,
    val num: Int,
    val den: Int,
    val fallback: Boolean,
    /**
     * v6.6 (E1): a grade exatamente como o cursor/synth devem lê-la (`.beatmap`, grade neural ou grade fixa).
     * Vai para o `grid.json` do projeto em TODA transcrição — sem isso, um `.beatmap` não confiável (ou ausente)
     * quantizava as notas numa grade e tocava em outra (1 compasso de atraso + deriva do BPM inteiro).
     */
    val json: String? = null,
    /**
     * v7.4: mudanças de fórmula de compasso (semínima de início, numerador, denominador) — vêm dos campos opcionais
     * `barNumbers`/`timeSigNumerators`/`timeSigDenominators` do próprio formato `.beatmap` v5 (ver [TxMeterSections]).
     */
    val meters: List<Triple<Double, Int, Int>> = emptyList()
) {
    val sixteenthSec: Double get() = 15.0 / bpm.coerceIn(30.0, 300.0)

    /** v7.4: instante (s) da posição musical [q] — inverso de [quarterAt], interpolando/extrapolando entre batidas. */
    fun secAtQuarter(q: Double): Double {
        val n = quarterPos.size
        if (n == 1) return frames[0] / 48000.0
        val a = when {
            q <= quarterPos[0] -> 0
            q >= quarterPos[n - 1] -> n - 2
            else -> beatIndexAt(q).coerceIn(0, n - 2)
        }
        val dq = quarterPos[a + 1] - quarterPos[a]
        if (dq <= 1e-9) return frames[a] / 48000.0
        return (frames[a] + (q - quarterPos[a]) * (frames[a + 1] - frames[a]) / dq) / 48000.0
    }

    /** v7.4: duração (semínimas) do compasso que começa em [q] (fórmula vigente em [meters]; senão a primária). */
    fun barLengthAt(q: Double): Double {
        var len = barQuarters
        for ((start, n, d) in meters) if (start <= q + 1e-6) len = n * 4.0 / d else break
        return len
    }

    /**
     * v6.7 (F2): a mesma grade com o Tempo 1 [shift] batidas adiante (negativo = atrás). Reescreve só o
     * `downbeatSample` do JSON e relê pelo mesmo leitor do cursor — notas, sync points e synth continuam na mesma grade.
     */
    fun shiftedDownbeat(shift: Int): TxGrid? {
        val src = json ?: return null
        val zero = quarterPos.indexOfFirst { kotlin.math.abs(it) < 1e-6 }
        val k = zero + shift
        if (zero < 0 || k !in frames.indices) return null
        val obj = runCatching { org.json.JSONObject(src) }.getOrNull() ?: return null
        obj.put("downbeatSample", Math.round(frames[k]))
        val moved = obj.toString()
        val g = ScoreSync.BeatGrid.fromBeatMapJson(moved) ?: return null
        if (g.frames.size != frames.size || kotlin.math.abs(g.quarterPos[k]) > 1e-6) return null
        return TxGrid(g.frames, g.quarterPos, g.barQuarters, bpm, num, den, fallback, moved, TxMeterSections.metersOf(moved, g.quarterPos))
    }

    /** Posição em semínimas de um instante (s) da linha do tempo do VS (interpola; extrapola nas pontas). */
    fun quarterAt(sec: Double): Double {
        val f = sec * 48000.0
        val n = frames.size
        if (n == 1) return quarterPos[0]
        val (a, b) = when {
            f <= frames[0] -> 0 to 1
            f >= frames[n - 1] -> (n - 2) to (n - 1)
            else -> {
                var lo = 0
                var hi = n - 1
                while (hi - lo > 1) {
                    val mid = (lo + hi) ushr 1
                    if (frames[mid] <= f) lo = mid else hi = mid
                }
                lo to hi
            }
        }
        val df = frames[b] - frames[a]
        if (df <= 1e-9) return quarterPos[a]
        return quarterPos[a] + (f - frames[a]) * (quarterPos[b] - quarterPos[a]) / df
    }

    /** Índice da batida que contém a posição [q] (semínimas). */
    fun beatIndexAt(q: Double): Int {
        var lo = 0
        var hi = quarterPos.size - 1
        if (q <= quarterPos[0]) return 0
        if (q >= quarterPos[hi]) return hi
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (quarterPos[mid] <= q) lo = mid else hi = mid
        }
        return lo
    }

    companion object {
        fun from(beatMapJson: String?): TxGrid {
            val payload = BeatMapPayload.parse(beatMapJson)
            val grid = ScoreSync.BeatGrid.fromBeatMapJson(beatMapJson)
            val num = payload?.timeSigNumerator ?: 4
            val den = payload?.timeSigDenominator ?: 4
            if (grid != null && payload != null) {
                return TxGrid(grid.frames, grid.quarterPos, grid.barQuarters, payload.bpm.toDouble(), num, den, false, beatMapJson,
                    TxMeterSections.metersOf(beatMapJson, grid.quarterPos))
            }
            // Sem mapa: grade reta (BPM do mapa não confiável ou 120) a partir do início do VS. Montada pelo MESMO
            // leitor do cursor (ScoreSync.BeatGrid), para que notas e sync points usem a mesma conta de semínimas.
            val bpm = (payload?.bpm?.toDouble() ?: 120.0).coerceIn(30.0, 300.0)
            val start = (payload?.downbeatSample ?: 0L).toDouble()
            val json = straightJson(bpm, num, den, start)
            val g = ScoreSync.BeatGrid.fromBeatMapJson(json)
            if (g != null) return TxGrid(g.frames, g.quarterPos, g.barQuarters, bpm, num, den, true, json)
            val count = STRAIGHT_BEATS
            val beatFrames = 48000.0 * 60.0 / bpm
            val f = DoubleArray(count) { start + it * beatFrames }
            val q = DoubleArray(count) { it.toDouble() }
            return TxGrid(f, q, num * 4.0 / den, bpm, num, den, true, null)
        }

        private const val STRAIGHT_BEATS = 4096

        /** Grade fixa em JSON no formato do `.beatmap` (lida pelo ScoreSync.BeatGrid). */
        fun straightJson(bpm: Double, num: Int, den: Int, startSample: Double, count: Int = STRAIGHT_BEATS): String {
            val step = 48000.0 * 60.0 / bpm
            return org.json.JSONObject().apply {
                put("version", BeatMapPayload.CURRENT_VERSION)
                put("sampleRate", 48000)
                put("source", "transcription")
                put("primaryBpm", bpm)
                put("primaryTimeSigNumerator", num)
                put("primaryTimeSigDenominator", den)
                put("rhythmicConfidenceHigh", true)
                put("gridAnchorSample", startSample.toLong())
                put("downbeatSample", startSample.toLong())
                put("firstBeatSample", startSample.toLong())
                put("beatFrames", org.json.JSONArray().apply { for (i in 0 until count) put(floor(startSample + i * step)) })
            }.toString()
        }
    }
}

/**
 * v6.7 (F2) — Fase do compasso pelos golpes da bateria transcrita (ADTOF).
 *
 * Num rock/pop em 4/4 o bumbo cai nos tempos 1 e 3 e a caixa no 2 e no 4. Quando o Tempo 1 do `.beatmap` está uma
 * batida fora, a caixa aparece nos tempos 1 e 3 da grade. Só desloca com evidência clara: caixa ≥ 3× mais em 1/3 do
 * que em 2/4 (≥ 16 golpes), nos DOIS tempos (caixa só no 3 = meio-tempo), bumbo ≥ 1,5× mais em 2/4, e o novo tempo 1
 * decidido com folga (bumbo + 2 × prato de ataque) entre as duas batidas candidatas. Fora de 4/4 e 2/4: nada muda.
 * Bancada (gabaritos .mid): Kiss → +1 (o Tempo 1 do .beatmap caía no tempo 4); Spring, A Vila, cenas sintéticas → 0;
 * Spring com o Tempo 1 errado de propósito → volta ao certo.
 */
object BarPhase {
    const val MIN_SNARES = 16
    const val SNARE_RATIO = 3.0
    const val KICK_RATIO = 1.5
    private const val TOL_SEC = 0.06

    class Counts(val kick: DoubleArray, val snare: DoubleArray, val crash: DoubleArray)

    /** Golpes por posição no compasso (0 = Tempo 1 atual), casando cada golpe com a batida mais próxima (± 60 ms). */
    fun counts(grid: TxGrid, hits: List<StudioTranscriber.TxNote>, beatsPerBar: Int): Counts? {
        val zero = grid.quarterPos.indexOfFirst { kotlin.math.abs(it) < 1e-6 }
        val f = grid.frames
        if (zero < 0 || f.size < 2 || beatsPerBar < 2) return null
        val kick = DoubleArray(beatsPerBar)
        val snare = DoubleArray(beatsPerBar)
        val crash = DoubleArray(beatsPerBar)
        for (h in hits) {
            val x = h.start * 48000.0
            var i = java.util.Arrays.binarySearch(f, x).let { if (it >= 0) it else (-it - 1) }
            if (i >= f.size || (i > 0 && x - f[i - 1] < f[i] - x)) i -= 1
            if (kotlin.math.abs(f[i] - x) > TOL_SEC * 48000.0) continue
            val p = Math.floorMod(i - zero, beatsPerBar)
            when (h.key) {
                35, 36 -> kick[p] += 1.0
                37, 38, 40 -> snare[p] += 1.0
                49, 52, 55, 57 -> crash[p] += 1.0
            }
        }
        return Counts(kick, snare, crash)
    }

    /** Batidas para mover o Tempo 1 (0 = manter). */
    fun shift(c: Counts): Int {
        val k = c.kick
        val s = c.snare
        if (k.size == 2) {
            return if (s[0] >= MIN_SNARES && s[0] >= SNARE_RATIO * s[1] && k[1] >= KICK_RATIO * k[0] && k[1] > 0) 1 else 0
        }
        if (k.size != 4) return 0
        val onOdd = s[0] + s[2]
        val onEven = s[1] + s[3]
        if (onOdd < MIN_SNARES || onOdd < SNARE_RATIO * onEven) return 0
        if (minOf(s[0], s[2]) < 0.25 * onOdd) return 0
        if (k[1] + k[3] < KICK_RATIO * (k[0] + k[2]) || k[1] + k[3] <= 0.0) return 0
        val s1 = k[1] + 2 * c.crash[1]
        val s3 = k[3] + 2 * c.crash[3]
        if (kotlin.math.abs(s1 - s3) < maxOf(4.0, 0.15 * (s1 + s3))) return 0
        return if (s1 > s3) 1 else -1
    }

    /** Só 4/4 e 2/4 (batida = semínima). */
    fun beatsPerBar(grid: TxGrid): Int = if (grid.den == 4 && (grid.num == 4 || grid.num == 2)) grid.num else 0

    /** Grade com o Tempo 1 conferido pela bateria + batidas movidas (0 = a mesma grade). */
    fun align(grid: TxGrid, drums: List<StudioTranscriber.TxNote>): Pair<TxGrid, Int> {
        val bpb = beatsPerBar(grid)
        if (drums.isEmpty() || bpb == 0) return grid to 0
        val shift = counts(grid, drums, bpb)?.let { shift(it) } ?: 0
        if (shift == 0) return grid to 0
        val moved = grid.shiftedDownbeat(shift) ?: return grid to 0
        return moved to shift
    }
}

/** Notas/golpes em segundos → MIDI interno quantizado na grade → partitura alphaTab (mesmo caminho do `.mid`). */
object TxScoreBuilder {
    private const val TPQ = 960
    /** v6.6: legato das pistas com altura, em semicolcheias (bateria: 1 tempo, fixo no toScore). */
    const val LEGATO_SLOTS = 1
    /**
     * v6.7 (F4): voz/melodia absorve até 1 colcheia de pausa — o PESTO corta a nota quando a confiança cai, e com 1
     * semicolcheia 25 das 41 pausas escritas na melodia do Spring não existiam (com 2: 6; com 4: 1, mas a duração certa
     * caía de 0,922 para 0,725 — 2 fica com 0,804).
     */
    const val VOICE_LEGATO_SLOTS = 2

    /** v6.7 (F3): legato por pista — guitarra/baixo não absorvem pausas nos tempos em tercina/sextina. */
    fun legatoFor(part: StudioTranscriber.Part): StudioMidiImport.LegatoRule = when (part) {
        StudioTranscriber.Part.VOCALS -> StudioMidiImport.LegatoRule(VOICE_LEGATO_SLOTS)
        StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS -> StudioMidiImport.LegatoRule(LEGATO_SLOTS, keepTupletRests = true)
        else -> StudioMidiImport.LegatoRule(LEGATO_SLOTS)
    }

    class Built(val score: Score, val barOffset: Int, val bars: Int, val cifra: List<String>?)

    /**
     * V7.5 (S25): o total da partitura conta a anacruse (e os compassos de notas que soam depois do fim do mapa);
     * o relatório diz isso em vez de "ajuste −1" (158 c. no relatório × 155 c. no Palco parecia erro de grade).
     */
    fun barsNote(barOffset: Int): String =
        if (barOffset >= 0) "" else " (inclui ${-barOffset} c. de anacruse antes do Tempo 1; o c. 1 da grade é o ${1 - barOffset}º da partitura)"

    /**
     * Origem (em semínimas) = início do compasso que contém a primeira nota OU o primeiro acorde (anacruse vira
     * deslocamento negativo). v7.1.9 (A6): função única, usada também pelo re-scan de solo — as duas origens não
     * podem divergir.
     */
    fun originQuarter(
        grid: TxGrid,
        parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>,
        chordBeats: List<String?>?
    ): Double {
        var minQ = Double.MAX_VALUE
        for ((_, notes) in parts) for (n in notes) minQ = minOf(minQ, grid.quarterAt(n.start))
        if (chordBeats != null) chordBeats.indexOfFirst { it != null }.takeIf { it >= 0 }?.let { minQ = minOf(minQ, grid.quarterPos[it]) }
        if (minQ == Double.MAX_VALUE) minQ = 0.0
        val barQ = grid.barQuarters
        val limit = StudioScoreMeta.BAR_OFFSET_LIMIT
        val firstBar = floor(minQ / barQ + 1e-6).toInt().coerceIn(-limit, 0)
        return firstBar * barQ
    }

    fun build(
        title: String,
        artist: String,
        grid: TxGrid,
        parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>,
        chordBeats: List<String?>?,
        /** v7.4: nome e programa GM por pista (null = os da [StudioTranscriber.Part]). */
        labels: List<Pair<String, Int>?> = emptyList()
    ): Built {
        val barQ = grid.barQuarters
        val q0 = originQuarter(grid, parts, chordBeats)
        val firstBar = Math.round(q0 / barQ).toInt()
        fun tick(sec: Double): Long = ((grid.quarterAt(sec) - q0) * TPQ).let { if (it < 0) -1L else it.toLong() }

        val notes = ArrayList<StudioMidiImport.MidiNote>()
        val names = HashMap<Int, String>()
        val programs = HashMap<Pair<Int, Int>, Int>()
        var channel = 0
        val legato = HashMap<Int, StudioMidiImport.LegatoRule>()
        parts.forEachIndexed { trackIdx, (part, raw) ->
            // v7.6.8 (F): teclado limpo (acordes num ataque só, harmônicos de pedal curtos e fracos fora)
            val list = if (part == StudioTranscriber.Part.KEYS) KeysClean.apply(raw) else raw
            if (list.isEmpty()) return@forEachIndexed
            legato[trackIdx] = legatoFor(part)
            val ch = if (part == StudioTranscriber.Part.DRUMS) 9 else { if (channel == 9) channel++; channel++.coerceAtMost(15) }
            val label = labels.getOrNull(trackIdx)
            names[trackIdx] = label?.first ?: part.label
            programs[trackIdx to ch] = label?.second ?: part.program
            for (n in list) {
                val s = tick(n.start)
                if (s < 0) continue
                val e = max(s + TPQ / 8, tick(n.end))
                notes.add(StudioMidiImport.MidiNote(s, e, n.key, n.velocity, ch, trackIdx, n.expr))
            }
        }
        // Só cifra (sem notas): uma faixa-guia para os nomes dos acordes
        val chordOnly = notes.isEmpty()
        if (chordOnly) {
            names[0] = "Cifra"
            programs[0 to 0] = 29
            val last = chordBeats?.indexOfLast { it != null } ?: 0
            notes.add(StudioMidiImport.MidiNote(((grid.quarterPos[last] - q0) * TPQ).toLong().coerceAtLeast(0), ((grid.quarterPos[last] - q0 + 1) * TPQ).toLong().coerceAtLeast(1), 52, 1, 0, 0))
        }
        val parsed = StudioMidiImport.Parsed(
            division = TPQ,
            notes = notes,
            // v7.4 (c): andamento por compasso pela grade real (antes 1 BPM para a música toda); a sincronia segue nos
            // sync points por compasso. Fórmula de compasso por seção (12/8 do TxMeterSections) na mesma grade.
            // v7.6.8 (D): BPM fixo da grade na introdução sem bateria
            tempos = TxMeterSections.tempoMap(grid, q0, q0 + (notes.maxOfOrNull { it.end } ?: 0L).toDouble() / TPQ + barQ, TPQ,
                KeysClean.drumEntry(parts)),
            timeSigs = timeSigsOf(grid, q0),
            trackNames = names,
            programs = programs
        )
        // v6.6 (E3): pausa de até 1 semicolcheia é absorvida (antes até 1 semínima: a voz dobrava de duração e as
        // pausas sumiam). Contra os .mid: duração certa (±1/16) voz 0,725 → 0,922, baixo Spring 0,811 → 0,863,
        // Kiss baixo 0,930 → 0,952 e guitarra 0,921 → 0,932. A bateria segue absorvendo até 1 tempo (toScore).
        val score = StudioMidiImport.toScore(parsed, title, artist, legatoSlots = LEGATO_SLOTS, tuplets = true, legatoByTrack = legato)
        var cifra: List<String>? = null
        if (chordBeats != null) {
            applyChords(score, grid, q0, chordBeats)
            cifra = cifraLines(grid, q0, score.masterBars.length.toInt(), chordBeats)
        }
        return Built(score, firstBar, score.masterBars.length.toInt(), cifra)
    }

    /** v7.4: fórmula de compasso no início e em cada mudança da grade (ticks a partir da origem [q0]). */
    private fun timeSigsOf(grid: TxGrid, q0: Double): List<Triple<Long, Int, Int>> {
        val out = arrayListOf(Triple(0L, grid.num, grid.den))
        for ((q, n, d) in grid.meters) {
            val t = ((q - q0) * TPQ).roundToLong()
            if (t <= 0L) out[0] = Triple(0L, n, d) else if (out.last().second != n || out.last().third != d) out.add(Triple(t, n, d))
        }
        return out
    }

    /** Nome do acorde na primeira batida de cada troca, na faixa de guitarra (ou na primeira faixa com altura). */
    private fun applyChords(score: Score, grid: TxGrid, q0: Double, chordBeats: List<String?>) {
        val tracks = score.tracks
        var target = -1
        for (i in 0 until tracks.length.toInt()) {
            val st = tracks[i].staves
            if (st.length > 0.0 && !st[0].isPercussion) { target = i; break }
        }
        if (target < 0) return
        val staff = tracks[target].staves[0]
        var last: String? = null
        for (b in 0 until staff.bars.length.toInt()) {
            val bar = staff.bars[b]
            val barStart = score.masterBars[b].start / TPQ
            if (bar.voices.length <= 0.0) continue
            val voice = bar.voices[0]
            for (bi in 0 until voice.beats.length.toInt()) {
                val beat = voice.beats[bi]
                val q = q0 + barStart + beat.playbackStart / TPQ
                val name = chordBeats.getOrNull(grid.beatIndexAt(q + 1e-6)) ?: continue
                if (name == last) continue
                StudioEditor.setChord(score, StudioEditor.BeatRef(track = target, bar = b, beat = bi), name)
                last = name
            }
        }
    }

    /** Cifra por compasso ("| G5 | G5 Bb5 |"), 4 compassos por linha, no formato da aba "Cifra". */
    private fun cifraLines(grid: TxGrid, q0: Double, bars: Int, chordBeats: List<String?>): List<String> {
        val out = ArrayList<String>()
        out.add("(Cifra gerada da transcrição — revise no ouvido)")
        val barQ = grid.barQuarters
        var line = StringBuilder()
        var prev: String? = null
        for (b in 0 until bars) {
            val names = ArrayList<String>()
            var q = q0 + b * barQ
            while (q < q0 + (b + 1) * barQ - 1e-6) {
                val c = chordBeats.getOrNull(grid.beatIndexAt(q + 1e-6))
                if (c != null && (names.isEmpty() || names.last() != c)) names.add(c)
                q += 1.0
            }
            val text = when {
                names.isEmpty() -> "N.C."
                names.size == 1 && names[0] == prev -> names[0]
                else -> names.joinToString(" ")
            }
            prev = names.lastOrNull() ?: prev
            if (b % 4 == 0) {
                if (line.isNotEmpty()) out.add(line.append("|").toString())
                line = StringBuilder()
                if (b % 16 == 0) out.add("")
            }
            line.append("| ").append(text.replace("N.C.", "-")).append(' ')
        }
        if (line.isNotEmpty()) out.add(line.append("|").toString())
        return out
    }
}

/** v7.6.5 — a partitura usa a grade validada no Palco quando ela existe (testes JVM em StageV765Test). */
/**
 * v7.6.8 (F) — limpeza do Teclado do MuScriptor: ataques a ≤ [CHORD_SEC] do 1º ataque do grupo viram um acorde só
 * (antes cada nota do acorde caía numa semicolcheia própria: "apojaturas" e quiálteras falsas) e notas curtas
 * (< [SHORT_SEC]) e fracas (velocidade < [WEAK_VEL]) — harmônicos do pedal — saem.
 */
internal object KeysClean {
    const val CHORD_SEC = 0.035
    const val SHORT_SEC = 0.06
    const val WEAK_VEL = 45

    fun apply(notes: List<StudioTranscriber.TxNote>): List<StudioTranscriber.TxNote> {
        val kept = notes.filter { it.end - it.start >= SHORT_SEC || it.velocity >= WEAK_VEL }.sortedBy { it.start }
        val out = ArrayList<StudioTranscriber.TxNote>(kept.size)
        var anchor = Double.NEGATIVE_INFINITY
        for (n in kept) {
            if (n.start - anchor > CHORD_SEC) anchor = n.start
            out.add(if (n.start == anchor) n else StudioTranscriber.TxNote(anchor, max(n.end, anchor + SHORT_SEC), n.key, n.velocity, n.expr))
        }
        return out
    }

    /** Entrada da bateria (s) nas notas da faixa DRUMS, para segurar o BPM da grade na introdução. */
    fun drumEntry(parts: List<Pair<StudioTranscriber.Part, List<StudioTranscriber.TxNote>>>): Double? {
        val drums = parts.firstOrNull { it.first == StudioTranscriber.Part.DRUMS }?.second ?: return null
        return TxGridSource.drumEntry(DoubleArray(drums.size) { drums[it].start })
    }
}

internal object TxGridSource {
    const val REPORT = "Grade: a mesma do Palco (unificada Beat This! + ADTOF ou revisada) — Beat This! não refeito; " +
        "notas, compassos, cursor e synth seguem o áudio por essa grade."

    /** Mapa do VS confiável que já é a grade unificada do Palco ou uma revisão manual do músico. */
    fun lockToPalco(beatMapJson: String?, fallback: Boolean): Boolean {
        if (fallback || beatMapJson.isNullOrBlank()) return false
        val p = BeatMapPayload.parse(beatMapJson) ?: return false
        if (!p.isTrusted && !p.isUserVerified) return false
        return p.isUserVerified || StageGridCache.isUnified(beatMapJson)
    }

    /**
     * v7.6.8 (C): grade do Palco para a partitura — o mapa da faixa travado ([lockToPalco]) ou, senão, o cache da grade
     * unificada (`grid_unified_v763`) do mesmo VS. null = o Estúdio escolhe a grade (Beat This! × .beatmap).
     */
    fun palcoGrid(beatMapJson: String?, fallback: Boolean, cachedUnified: String?): String? = when {
        lockToPalco(beatMapJson, fallback) -> beatMapJson
        lockToPalco(cachedUnified, false) -> cachedUnified
        else -> null
    }

    /** Entrada da bateria: 1º ataque com ≥ [ENTRY_HITS] ataques nos [ENTRY_WINDOW] s seguintes (null = não achou). */
    fun drumEntry(onsets: DoubleArray): Double? {
        val sorted = onsets.sorted()
        var j = 0
        for (i in sorted.indices) {
            if (j < i) j = i
            while (j + 1 < sorted.size && sorted[j + 1] - sorted[i] <= ENTRY_WINDOW) j++
            if (j - i + 1 >= ENTRY_HITS) return sorted[i]
        }
        return null
    }

    /**
     * v7.6.8 (C): batidas antes da entrada da bateria (introdução sem bateria, rubato) trocadas pela régua estável do
     * groove (mediana dos [RULER_BEATS] intervalos seguintes), projetada para trás. Abandoned: a intro virava compassos
     * a 151,9 / 214,3 / 266,7 BPM — com a régua, a intro fica no BPM do groove. Retorna o par (batidas, nº trocadas).
     */
    fun straightenIntro(beats: DoubleArray, entrySec: Double): Pair<DoubleArray, Int> {
        val e = beats.indexOfFirst { it >= entrySec - ENTRY_TOL }
        if (e < MIN_INTRO_BEATS || e + RULER_BEATS >= beats.size) return beats to 0
        val ibi = (e until e + RULER_BEATS).map { beats[it + 1] - beats[it] }.sorted()[RULER_BEATS / 2]
        if (ibi <= 0.0) return beats to 0
        val out = beats.copyOf()
        for (k in 0 until e) out[k] = beats[e] - (e - k) * ibi
        val first = out.indexOfFirst { it >= 0.0 }.coerceAtLeast(0)
        return out.copyOfRange(first, out.size) to e - first
    }

    /** Aplica [straightenIntro] ao JSON da grade neural (frames a 48 kHz; Tempo 1 segue a mesma batida). */
    fun neuralJson(json: String, stable: Boolean, onsets: DoubleArray?, report: MutableList<String>): String {
        if (!stable || onsets == null) return json
        val entry = drumEntry(onsets) ?: return json
        return runCatching {
            val obj = JSONObject(json)
            val arr = obj.getJSONArray("beatFrames")
            val beats = DoubleArray(arr.length()) { arr.getDouble(it) / 48000.0 }
            val (fixed, n) = straightenIntro(beats, entry)
            if (n == 0) return json
            val dropped = beats.size - fixed.size
            val down = obj.optLong("downbeatSample", 0L) / 48000.0
            val di = beats.indices.minByOrNull { abs(beats[it] - down) } ?: 0
            val newDown = fixed[(di - dropped).coerceIn(0, fixed.size - 1)]
            obj.put("beatFrames", JSONArray().apply { for (b in fixed) put(floor(b * 48000.0)) })
            obj.put("gridAnchorSample", (fixed[0] * 48000).toLong())
            obj.put("downbeatSample", (newDown * 48000).toLong())
            obj.put("firstBeatSample", (newDown * 48000).toLong())
            report.add(String.format(Locale.US, "Grade neural: %d batida(s) da introdução sem bateria (até %.1f s) na régua " +
                "estável do groove (rubato não vira mudança de andamento).", n, entry))
            obj.toString()
        }.getOrDefault(json)
    }

    private const val ENTRY_HITS = 8
    private const val ENTRY_WINDOW = 4.0
    private const val ENTRY_TOL = 0.08
    private const val MIN_INTRO_BEATS = 4
    private const val RULER_BEATS = 16
}

/**
 * v7.6.6 — arquivos derivados do cache da transcrição (`vs22.f32` do MuScriptor/portão de vazamento e `<stem>_harm.f32`
 * do HPSS) carimbados pela ORIGEM (tamanho + data do VS ou do stem — nova separação = stem novo = carimbo novo).
 * Antes eram reaproveitados só por existirem: VS trocado ou stems re-separados liam o áudio antigo, e um arquivo
 * truncado por morte do processo era reaproveitado. Gravação em `.tmp` + rename; versões antigas e `.tmp` são apagados.
 */
internal object TxDerived {
    fun stampOf(src: File): String = "${src.length()}_${src.lastModified()}"

    fun vs22(work: File, vsPcm: String): File = File(work, "vs22_${stampOf(File(vsPcm))}.f32")

    /** v7.6.8: centro e lados (22,05 kHz) da grade neural do Estúdio, carimbados pelo VS. */
    fun gridMid(work: File, vsPcm: String): File = File(work, "gridmid_${stampOf(File(vsPcm))}.f32")

    fun gridSide(work: File, vsPcm: String): File = File(work, "gridside_${stampOf(File(vsPcm))}.f32")

    /** Apaga as versões antigas de [target] (outro carimbo, legado ou `.tmp`). */
    fun prune(target: File) {
        target.parentFile?.listFiles()?.forEach { if (isStale(it.name, target.name)) it.delete() }
    }

    fun harm(work: File, stemPath: String): File {
        val s = File(stemPath)
        return File(work, "${s.nameWithoutExtension}_harm_${stampOf(s)}.f32")
    }

    /** Base do nome sem o carimbo ("vs22", "guitar_harm"). */
    fun baseOf(name: String): String = name.removeSuffix(".tmp").removeSuffix(".f32").replace(Regex("_\\d+_\\d+$"), "")

    /** Versões do mesmo derivado que não são [keep]: nome legado sem carimbo, outro carimbo ou `.tmp` interrompido. */
    fun isStale(name: String, keep: String): Boolean {
        if (name == keep) return false
        if (!name.endsWith(".f32") && !name.endsWith(".f32.tmp")) return false
        return baseOf(name) == baseOf(keep)
    }

    /** Garante [target]: reaproveita só o carimbado; senão grava em `.tmp` e renomeia. Apaga as versões antigas. */
    fun ensure(target: File, write: (String) -> Boolean): Boolean {
        prune(target)
        if (target.isFile && target.length() > 0) return true
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.delete()
        if (!write(tmp.absolutePath) || !tmp.isFile || !tmp.renameTo(target)) {
            tmp.delete()
            return false
        }
        return true
    }
}

/**
 * V7.5 (S25 G2) — o portão "onde o teclado domina" só vale com teclado de verdade no stem de piano: RMS ≥ 12% do stem
 * de guitarra (o mesmo corte do "stem quase vazio") E acima de [FLOOR_DBFS].
 */
internal object KeysGate {
    const val FLOOR_DBFS = -60.0
    const val REL = 0.12

    fun dbfs(rms: Double): Double = 20 * kotlin.math.log10(kotlin.math.max(1e-6, rms))

    fun pianoActive(pianoRms: Double, guitarRms: Double): Boolean = dbfs(pianoRms) > FLOOR_DBFS && pianoRms >= REL * guitarRms

    fun offLine(pianoRms: Double): String =
        "Teclado (piano): stem vazio (${String.format(Locale.US, "%.0f", dbfs(pianoRms))} dBFS) — portão \"onde o teclado domina\" " +
            "desligado; o stem Outros sozinho não corta a guitarra."

    /** v7.8.5-1: uma vez por transcrição, e a dica do piano só se a linha "Teclado" ([silentLine]) ainda não a trouxe. */
    fun reportOff(pianoRms: Double, report: MutableList<String>) {
        val line = offLine(pianoRms)
        if (report.any { it.startsWith(line) }) return
        report.add(if (report.any { EMPTY_PIANO_HINT in it }) line else "$line $EMPTY_PIANO_HINT")
    }

    /**
     * V7.6: o htdemucs_6s só põe PIANO no stem de piano — synth lead, órgão e teclado com efeito vão para Outros (WTLAD:
     * piano −72 dBFS e nenhum segundo acima de −52 dBFS na bancada, com o solo de teclado em Outros/Guitarra).
     */
    const val EMPTY_PIANO_HINT = "Stem de piano vazio — teclado provavelmente em Outros."

    /** Linha do "stem quase vazio" (fora do run: o texto do piano ganha a dica de onde o teclado foi parar). */
    fun silentLine(part: StudioTranscriber.Part, rms: Double): String =
        "${part.label}: stem quase vazio (${String.format(Locale.US, "%.0f", dbfs(rms))} dBFS) — ignorado." +
            if (part == StudioTranscriber.Part.KEYS) " $EMPTY_PIANO_HINT" else ""
}
