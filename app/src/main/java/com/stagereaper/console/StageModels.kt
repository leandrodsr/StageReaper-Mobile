package com.stagereaper.console

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32

data class MusicianProfile(
    val name: String = "",
    val instrument: String = "",
    val tuningNotes: String = "",
    val photoBase64: String? = null,
    /** v7.1 (Frente 4): "Meu Equipamento / Setup" — vai no backup .JSON/.ZIP junto do perfil. */
    val setup: GearSetup = GearSetup()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("instrument", instrument)
        put("tuningNotes", tuningNotes)
        if (photoBase64 != null) put("photoBase64", photoBase64)
        put("setup", setup.toJson())
    }

    companion object {
        fun fromJson(obj: JSONObject?): MusicianProfile {
            if (obj == null) return MusicianProfile()
            return MusicianProfile(
                name = obj.optString("name", ""),
                instrument = obj.optString("instrument", ""),
                tuningNotes = obj.optString("tuningNotes", ""),
                photoBase64 = obj.optString("photoBase64", "").ifBlank { null },
                setup = GearSetup.fromJson(obj.optJSONObject("setup"))
            )
        }
    }
}

data class MixerState(
    val masterVolume: Float = 1.0f,
    val activePreset: String = "Flat / Neutro",
    val inputGainDb: Float = 0f,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val hpfEnabled: Boolean = false,
    val gateEnabled: Boolean = false,
    val compEnabled: Boolean = false,
    val limiterEnabled: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("masterVolume", masterVolume.toDouble())
        put("activePreset", activePreset)
        put("inputGainDb", inputGainDb.toDouble())
        put("eqLowDb", eqLowDb.toDouble())
        put("eqMidDb", eqMidDb.toDouble())
        put("eqHighDb", eqHighDb.toDouble())
        put("hpfEnabled", hpfEnabled)
        put("gateEnabled", gateEnabled)
        put("compEnabled", compEnabled)
        put("limiterEnabled", limiterEnabled)
    }

    companion object {
        fun fromJson(obj: JSONObject?): MixerState {
            if (obj == null) return MixerState()
            return MixerState(
                masterVolume = obj.optDouble("masterVolume", 1.0).toFloat().coerceIn(0f, 1.5f),
                activePreset = MixerPresetNames.migrate(obj.optString("activePreset", "Flat / Neutro").ifBlank { "Flat / Neutro" }),
                inputGainDb = obj.optDouble("inputGainDb", 0.0).toFloat().coerceIn(-12f, 24f),
                eqLowDb = obj.optDouble("eqLowDb", 0.0).toFloat().coerceIn(-12f, 12f),
                eqMidDb = obj.optDouble("eqMidDb", 0.0).toFloat().coerceIn(-12f, 12f),
                eqHighDb = obj.optDouble("eqHighDb", 0.0).toFloat().coerceIn(-12f, 12f),
                hpfEnabled = obj.optBoolean("hpfEnabled", false),
                gateEnabled = obj.optBoolean("gateEnabled", false),
                compEnabled = obj.optBoolean("compEnabled", false),
                limiterEnabled = obj.optBoolean("limiterEnabled", true)
            )
        }
    }
}

data class SongSection(
    val label: String,
    val timeSec: Float? = null,
    val lineIndex: Int = 0
)

data class SyncedLyricLine(
    val timeSec: Float,
    val text: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("timeSec", timeSec.toDouble())
        put("text", text)
    }

    companion object {
        fun fromJson(obj: JSONObject): SyncedLyricLine {
            return SyncedLyricLine(
                timeSec = obj.optDouble("timeSec", 0.0).toFloat(),
                text = obj.optString("text", "")
            )
        }
    }
}

/**
 * Impressão digital do PCM em cache do VS (estéreo 16-bit a 48 kHz).
 * Liga um mapa revisado à faixa EXATA: se o áudio mudar (reimportação, outro arquivo com o mesmo nome),
 * a edição manual deixa de valer e o app volta para a detecção automática em vez de desalinhar o clique.
 */
object VsTrackFingerprint {
    const val ALGORITHM = "pcm48k-crc32-v1"
    private const val CHUNK_BYTES = 65536
    private const val BYTES_PER_FRAME = 4L // estéreo, 16 bits

    /** Calcula o fingerprint lendo 5 trechos do arquivo (início, 1/4, meio, 3/4, fim). Faça fora da UI thread. */
    fun compute(file: File): String? = runCatching {
        if (!file.exists() || !file.isFile) return null
        val length = file.length()
        if (length < BYTES_PER_FRAME) return null
        val crc = CRC32()
        val buffer = ByteArray(CHUNK_BYTES)
        RandomAccessFile(file, "r").use { raf ->
            val positions = listOf(0L, length / 4, length / 2, (length * 3) / 4, (length - CHUNK_BYTES).coerceAtLeast(0L))
                .map { it - (it % BYTES_PER_FRAME) }
                .distinct()
            for (pos in positions) {
                raf.seek(pos)
                val toRead = minOf(CHUNK_BYTES.toLong(), length - pos).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read > 0) crc.update(buffer, 0, read)
            }
        }
        "$ALGORITHM:${length / BYTES_PER_FRAME}:${java.lang.Long.toHexString(crc.value)}"
    }.getOrNull()

    fun compute(filePath: String): String? = if (filePath.isBlank()) null else compute(File(filePath))

    /** Quantidade de frames 48 kHz codificada no fingerprint (ou null se inválido). */
    fun framesOf(fingerprint: String): Long? {
        val parts = fingerprint.split(':')
        if (parts.size != 3 || parts[0] != ALGORITHM) return null
        return parts[1].toLongOrNull()
    }
}

/** Candidato de andamento da prova real (1×, 0,5×, 2×, 1,5×, ⅔×) com as porcentagens da análise. */
data class BeatMapTempoCandidate(
    val bpm: Float,
    val ratio: Float = 1f,
    val adherencePct: Float = 0f,
    val stabilityPct: Float = 0f,
    val confidencePct: Float = 0f,
    val scorePct: Float = 0f,
    val firstHalfBpm: Float = 0f,
    val secondHalfBpm: Float = 0f,
    val phaseSample: Long = 0L,
    val selected: Boolean = false
) {
    /** Rótulo curto da relação com o BPM escolhido, para a UI ("1×", "½×", "2×", "1,5×", "⅔×"). */
    val ratioLabel: String
        get() = when {
            kotlin.math.abs(ratio - 1f) < 0.02f -> "1×"
            kotlin.math.abs(ratio - 0.5f) < 0.02f -> "½×"
            kotlin.math.abs(ratio - 2f) < 0.02f -> "2×"
            kotlin.math.abs(ratio - 1.5f) < 0.02f -> "1,5×"
            kotlin.math.abs(ratio - 2f / 3f) < 0.02f -> "⅔×"
            kotlin.math.abs(ratio - 0.75f) < 0.02f -> "¾×"
            kotlin.math.abs(ratio - 1f / 3f) < 0.02f -> "⅓×"
            else -> String.format(Locale.US, "%.2f×", ratio)
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("bpm", bpm.toDouble())
        put("ratio", ratio.toDouble())
        put("adherencePct", adherencePct.toDouble())
        put("stabilityPct", stabilityPct.toDouble())
        put("confidencePct", confidencePct.toDouble())
        put("scorePct", scorePct.toDouble())
        put("firstHalfBpm", firstHalfBpm.toDouble())
        put("secondHalfBpm", secondHalfBpm.toDouble())
        put("phaseSample", phaseSample)
        put("selected", selected)
    }

    companion object {
        fun fromJson(obj: JSONObject): BeatMapTempoCandidate = BeatMapTempoCandidate(
            bpm = obj.optDouble("bpm", 0.0).toFloat(),
            ratio = obj.optDouble("ratio", 1.0).toFloat(),
            adherencePct = obj.optDouble("adherencePct", 0.0).toFloat().coerceIn(0f, 100f),
            stabilityPct = obj.optDouble("stabilityPct", 0.0).toFloat().coerceIn(0f, 100f),
            confidencePct = obj.optDouble("confidencePct", 0.0).toFloat().coerceIn(0f, 100f),
            scorePct = obj.optDouble("scorePct", 0.0).toFloat().coerceIn(0f, 100f),
            firstHalfBpm = obj.optDouble("firstHalfBpm", 0.0).toFloat(),
            secondHalfBpm = obj.optDouble("secondHalfBpm", 0.0).toFloat(),
            phaseSample = obj.optLong("phaseSample", 0L),
            selected = obj.optBoolean("selected", false)
        )
    }
}

enum class BeatMapSource(val wireName: String) {
    AUTO("auto"),
    MANUAL("manual");

    companion object {
        fun fromWire(value: String?, userVerified: Boolean): BeatMapSource = when {
            value.equals("manual", ignoreCase = true) -> MANUAL
            value.equals("auto", ignoreCase = true) -> AUTO
            userVerified -> MANUAL
            else -> AUTO
        }
    }
}

/**
 * Visão tipada e versionada do payload `.beatmap.json` exportado pelo motor nativo.
 * Todas as posições são samples a 48 kHz na linha do tempo original do VS.
 *
 * Separação explícita:
 *  - [firstAudibleSample]: primeiro som útil depois do filtro anti-ruído;
 *  - [gridAnchorSample]: primeira batida da grade (pode ser anacruse);
 *  - [downbeatSample]: Tempo 1 (o "Ponto Zero" usado pelo Count-In e por `seekVsToZeroPoint`).
 *
 * O [rawJson] é mantido intacto para reimportação no motor (`importVsBeatMapJson`).
 */
data class BeatMapPayload(
    val version: Int,
    val sampleRate: Int,
    val trackFrames: Long,
    val source: BeatMapSource,
    val bpm: Float,
    val timeSigNumerator: Int,
    val timeSigDenominator: Int,
    val subdivision: Int,
    val lockMode: Int,
    val firstAudibleSample: Long,
    val gridAnchorSample: Long,
    val downbeatSample: Long,
    val adherencePct: Float,
    val stabilityPct: Float,
    val confidencePct: Float,
    val firstHalfBpm: Float,
    val secondHalfBpm: Float,
    val regularityScore: Float,
    val rhythmicConfidenceHigh: Boolean,
    val isUserVerified: Boolean,
    val hasMeterChanges: Boolean,
    val tempoChangeCount: Int,
    val meterChangeCount: Int,
    val candidates: List<BeatMapTempoCandidate>,
    val autoBpm: Float,
    val autoDownbeatSample: Long,
    val manualLastAction: String,
    val beatCount: Int,
    val rawJson: String,
    /** Sensação do 6/8 (colcheias = padrão do app; pontuada = 2 pulsos). BPM sempre em semínimas (v5). */
    val compoundSixEightFeel: Int = NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS,
    /** Etapa 4: maior desvio (ms) entre uma grade reta e o andamento real (banda ao vivo sem click). */
    val tempoDriftMs: Float = 0f,
    /** Etapa 4: o detector trocou a grade reta pelo mapa que acompanha a deriva de andamento. */
    val autoFollowsDrift: Boolean = false,
    /** Etapa 4: ataque nas batidas ÷ ataque entre batidas (~1 = grade solta; ≥ 1,6 = travada). */
    val phaseLockRatio: Float = 0f
) {
    val isManual: Boolean get() = source == BeatMapSource.MANUAL || isUserVerified
    val isTrusted: Boolean get() = isUserVerified || rhythmicConfidenceHigh
    val downbeatSec: Float get() = (downbeatSample.toDouble() / SAMPLE_RATE_48K).toFloat()
    val firstAudibleSec: Float get() = if (firstAudibleSample < 0L) -1f else (firstAudibleSample.toDouble() / SAMPLE_RATE_48K).toFloat()
    val selectedCandidate: BeatMapTempoCandidate? get() = candidates.firstOrNull { it.selected }
    val alternativeCandidates: List<BeatMapTempoCandidate> get() = candidates.filterNot { it.selected }

    /** Confiança baixa: a UI deve sugerir revisão (escolher candidato / marcar o Tempo 1). */
    val needsReview: Boolean get() = !isUserVerified && (!rhythmicConfidenceHigh || confidencePct in 0.01f..54.99f)

    /** O mapa pertence a uma faixa com este número de frames (tolerância de 1 frame). */
    fun matchesTrackFrames(frames: Long): Boolean =
        trackFrames <= 0L || frames <= 0L || kotlin.math.abs(trackFrames - frames) <= 1L

    companion object {
        /** v5: BPM sempre em semínimas (o 6/8 pontuado da v4 guardava semínima pontuada) + diagnósticos de deriva. */
        const val CURRENT_VERSION = 5
        const val SAMPLE_RATE_48K = 48000

        /**
         * Lê payloads nativos v3/v4 (e o JSON legado gerado em Kotlin, v2). Retorna null se não for um mapa
         * utilizável ou se não estiver em 48 kHz.
         */
        fun parse(raw: String?): BeatMapPayload? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val sr = obj.optInt("sampleRate", SAMPLE_RATE_48K)
                if (sr != SAMPLE_RATE_48K) return null
                val tsNum = obj.optInt("primaryTimeSigNumerator", obj.optInt("timeSigNum", 4)).coerceIn(1, 16)
                val tsDen = obj.optInt("primaryTimeSigDenominator", obj.optInt("timeSigDen", 4)).let { if (it == 8) 8 else 4 }
                val feel = obj.optInt("compoundSixEightFeel", NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS).let {
                    if (it == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED) it else NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS
                }
                // v4 e anteriores: 6/8 pontuado guardava o BPM em semínimas pontuadas (mesma conversão do motor)
                val legacyFactor = if (obj.optInt("version", 1) < 5 && tsDen == 8 && tsNum >= 6 && tsNum % 3 == 0 &&
                    feel == NativeAudioBridge.SIX_EIGHT_TWO_DOTTED
                ) 1.5f else 1f
                val bpm = obj.optDouble("primaryBpm", obj.optDouble("bpm", 0.0)).toFloat() * legacyFactor
                if (bpm !in 30f..300f) return null

                val beatFrames = obj.optJSONArray("beatFrames")
                val legacyBeats = obj.optJSONArray("beats")
                val beatCount = beatFrames?.length() ?: legacyBeats?.length() ?: 0
                val firstBeat = obj.optLong("firstBeatSample", 0L).coerceAtLeast(0L)
                val verified = obj.optBoolean("isUserVerified", false)

                val candidates = mutableListOf<BeatMapTempoCandidate>()
                obj.optJSONArray("tempoCandidates")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { c ->
                            val parsed = BeatMapTempoCandidate.fromJson(c)
                            val cand = if (legacyFactor != 1f) parsed.copy(
                                bpm = parsed.bpm * legacyFactor,
                                firstHalfBpm = parsed.firstHalfBpm * legacyFactor,
                                secondHalfBpm = parsed.secondHalfBpm * legacyFactor
                            ) else parsed
                            if (cand.bpm in 30f..300f) candidates.add(cand)
                        }
                    }
                }
                val auto = obj.optJSONObject("autoDetection")
                val manual = obj.optJSONObject("manualEdit")

                BeatMapPayload(
                    version = obj.optInt("version", 1),
                    sampleRate = sr,
                    trackFrames = obj.optLong("trackFrames", -1L),
                    source = BeatMapSource.fromWire(obj.optString("source", ""), verified),
                    bpm = bpm,
                    timeSigNumerator = tsNum,
                    timeSigDenominator = tsDen,
                    subdivision = obj.optInt("detectedSubdivision", obj.optInt("subdivision", 1)).coerceIn(1, 4),
                    lockMode = obj.optInt("lockMode", 0),
                    firstAudibleSample = obj.optLong("firstAudibleSample", -1L),
                    gridAnchorSample = obj.optLong("gridAnchorSample", firstBeat).coerceAtLeast(0L),
                    downbeatSample = obj.optLong("downbeatSample", firstBeat).coerceAtLeast(0L),
                    adherencePct = obj.optDouble("adherencePct", 0.0).toFloat().coerceIn(0f, 100f),
                    stabilityPct = obj.optDouble("stabilityPct", 0.0).toFloat().coerceIn(0f, 100f),
                    confidencePct = obj.optDouble("confidencePct", 0.0).toFloat().coerceIn(0f, 100f),
                    firstHalfBpm = obj.optDouble("firstHalfBpm", 0.0).toFloat() * legacyFactor,
                    secondHalfBpm = obj.optDouble("secondHalfBpm", 0.0).toFloat() * legacyFactor,
                    regularityScore = obj.optDouble("regularityScore", 0.0).toFloat().coerceIn(0f, 1f),
                    rhythmicConfidenceHigh = obj.optBoolean("rhythmicConfidenceHigh", false),
                    isUserVerified = verified,
                    hasMeterChanges = obj.optBoolean("hasMeterChanges", false),
                    tempoChangeCount = obj.optInt("tempoChangeCount", 0),
                    meterChangeCount = obj.optInt("meterChangeCount", 0),
                    candidates = candidates,
                    autoBpm = auto?.optDouble("bpm", (bpm / legacyFactor).toDouble())?.toFloat()?.times(legacyFactor) ?: bpm,
                    autoDownbeatSample = auto?.optLong("downbeatSample", firstBeat) ?: firstBeat,
                    manualLastAction = manual?.optString("lastAction", "") ?: "",
                    beatCount = beatCount,
                    rawJson = raw,
                    compoundSixEightFeel = feel,
                    tempoDriftMs = obj.optDouble("tempoDriftMs", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f,
                    autoFollowsDrift = obj.optBoolean("autoFollowsDrift", false),
                    phaseLockRatio = obj.optDouble("phaseLockRatio", 0.0).toFloat().takeIf { it.isFinite() } ?: 0f
                )
            }.getOrNull()
        }
    }
}

data class VsTrackItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val filePath: String,
    val originalFileName: String = "",
    val durationSec: Float = 0f,
    val sampleRate: Int = 48000,
    val formatInfo: String = "WAV/PCM",
    val detectedBpm: Float = 0f,
    val detectedTimeSigNum: Int = 4,
    val detectedTimeSigDen: Int = 4,
    val detectedSubdivision: Int = 1,
    /** Mapa efetivo (compatível com a Etapa 1): manual válido para esta faixa, senão o automático. */
    val beatMapPayload: String = "",
    /** Fingerprint do PCM em cache ([VsTrackFingerprint]); vazio até ser calculado. */
    val audioFingerprint: String = "",
    /** Última detecção AUTOMÁTICA completa (nunca sobrescreve a edição manual). */
    val autoBeatMapPayload: String = "",
    /** Mapa revisado pelo músico (Tempo 1, ×2/÷2, candidato escolhido...). */
    val manualBeatMapPayload: String = "",
    /** Fingerprint da faixa no momento em que a edição manual foi salva. */
    val manualBeatMapFingerprint: String = ""
) {
    val autoBeatMap: BeatMapPayload? get() = BeatMapPayload.parse(autoBeatMapPayload)
    val manualBeatMap: BeatMapPayload? get() = BeatMapPayload.parse(manualBeatMapPayload)

    /**
     * Existe um .beatmap salvo com tempo confiável (o [detectedBpm] só é gravado a partir de mapa confiável
     * ou revisado). Leitura barata, sem reparsear o JSON — usada na exibição do Setlist.
     */
    val hasLinkedBeatMap: Boolean
        get() = (beatMapPayload.isNotBlank() || autoBeatMapPayload.isNotBlank() || manualBeatMapPayload.isNotBlank()) &&
            detectedBpm in 30f..300f

    /**
     * A edição manual só vale para o MESMO áudio: com fingerprints conhecidos eles precisam bater;
     * sem fingerprint salvo (mapa legado), confere pelo menos o número de frames da faixa.
     */
    fun isManualBeatMapValidFor(currentFingerprint: String = audioFingerprint): Boolean {
        val manual = manualBeatMap ?: return false
        if (manualBeatMapFingerprint.isNotBlank() && currentFingerprint.isNotBlank()) {
            return manualBeatMapFingerprint == currentFingerprint
        }
        val frames = VsTrackFingerprint.framesOf(currentFingerprint)
            ?: (durationSec.toDouble() * BeatMapPayload.SAMPLE_RATE_48K).toLong()
        return manual.matchesTrackFrames(frames)
    }

    /** Payload que deve ir para o motor: manual válido > automático > legado. */
    fun resolveEffectiveBeatMapPayload(currentFingerprint: String = audioFingerprint): String = when {
        isManualBeatMapValidFor(currentFingerprint) -> manualBeatMapPayload
        autoBeatMapPayload.isNotBlank() -> autoBeatMapPayload
        manualBeatMapPayload.isNotBlank() -> ""  // manual de outro áudio: descartado, nunca aplicado
        else -> beatMapPayload
    }

    /**
     * Registra uma nova detecção automática. Preserva a edição manual existente; o mapa efetivo só muda
     * se não houver edição manual válida para esta faixa.
     */
    fun withAutoBeatMap(payloadJson: String, fingerprint: String = audioFingerprint): VsTrackItem {
        val parsed = BeatMapPayload.parse(payloadJson) ?: return this
        val next = copy(
            audioFingerprint = fingerprint.ifBlank { audioFingerprint },
            autoBeatMapPayload = payloadJson
        )
        val effective = next.resolveEffectiveBeatMapPayload()
        val effectiveParsed = BeatMapPayload.parse(effective)
        return next.copy(
            beatMapPayload = effective,
            detectedBpm = (effectiveParsed ?: parsed).bpm.takeIf { (effectiveParsed ?: parsed).isTrusted } ?: detectedBpm,
            detectedTimeSigNum = (effectiveParsed ?: parsed).timeSigNumerator,
            detectedTimeSigDen = (effectiveParsed ?: parsed).timeSigDenominator,
            detectedSubdivision = (effectiveParsed ?: parsed).subdivision
        )
    }

    /** Salva a revisão manual vinculada ao fingerprint atual; ela passa a ser o mapa efetivo. */
    fun withManualBeatMap(payloadJson: String, fingerprint: String = audioFingerprint): VsTrackItem {
        val parsed = BeatMapPayload.parse(payloadJson) ?: return this
        val fp = fingerprint.ifBlank { audioFingerprint }
        return copy(
            audioFingerprint = fp,
            manualBeatMapPayload = payloadJson,
            manualBeatMapFingerprint = fp,
            beatMapPayload = payloadJson,
            detectedBpm = parsed.bpm,
            detectedTimeSigNum = parsed.timeSigNumerator,
            detectedTimeSigDen = parsed.timeSigDenominator,
            detectedSubdivision = parsed.subdivision
        )
    }

    /** Descarta a revisão manual e volta para a detecção automática. */
    fun clearManualBeatMap(): VsTrackItem {
        val auto = autoBeatMap
        return copy(
            manualBeatMapPayload = "",
            manualBeatMapFingerprint = "",
            beatMapPayload = autoBeatMapPayload,
            detectedBpm = auto?.bpm?.takeIf { auto.isTrusted } ?: detectedBpm,
            detectedTimeSigNum = auto?.timeSigNumerator ?: detectedTimeSigNum,
            detectedTimeSigDen = auto?.timeSigDenominator ?: detectedTimeSigDen,
            detectedSubdivision = auto?.subdivision ?: detectedSubdivision
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("filePath", filePath)
        put("originalFileName", originalFileName.ifBlank { File(filePath).name })
        put("durationSec", durationSec.toDouble())
        put("sampleRate", sampleRate)
        put("formatInfo", formatInfo)
        put("detectedBpm", detectedBpm.toDouble())
        put("detectedTimeSigNum", detectedTimeSigNum)
        put("detectedTimeSigDen", detectedTimeSigDen)
        put("detectedSubdivision", detectedSubdivision)
        if (beatMapPayload.isNotEmpty()) put("beatMapPayload", beatMapPayload)
        put("beatMapModelVersion", BeatMapPayload.CURRENT_VERSION)
        if (audioFingerprint.isNotEmpty()) put("audioFingerprint", audioFingerprint)
        if (autoBeatMapPayload.isNotEmpty()) put("autoBeatMapPayload", autoBeatMapPayload)
        if (manualBeatMapPayload.isNotEmpty()) put("manualBeatMapPayload", manualBeatMapPayload)
        if (manualBeatMapFingerprint.isNotEmpty()) put("manualBeatMapFingerprint", manualBeatMapFingerprint)
    }

    companion object {
        fun fromJson(obj: JSONObject): VsTrackItem {
            val rawPath = obj.optString("filePath", "")
            val rawOrigName = obj.optString("originalFileName", "").ifBlank {
                rawPath.substringAfterLast('/').substringBefore('?')
            }
            val legacyPayload = obj.optString("beatMapPayload", "")
            var autoPayload = obj.optString("autoBeatMapPayload", "")
            var manualPayload = obj.optString("manualBeatMapPayload", "")
            // Migração de workspaces antigos (um único payload): separa automático x manual pelo próprio JSON
            if (autoPayload.isBlank() && manualPayload.isBlank() && legacyPayload.isNotBlank()) {
                val legacy = BeatMapPayload.parse(legacyPayload)
                if (legacy?.isManual == true) manualPayload = legacyPayload else autoPayload = legacyPayload
            }
            return VsTrackItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title", ""),
                filePath = rawPath,
                originalFileName = rawOrigName,
                durationSec = obj.optDouble("durationSec", 0.0).toFloat(),
                sampleRate = obj.optInt("sampleRate", 48000),
                formatInfo = obj.optString("formatInfo", "WAV/PCM"),
                detectedBpm = obj.optDouble("detectedBpm", 0.0).toFloat().coerceIn(0f, 320f),
                detectedTimeSigNum = obj.optInt("detectedTimeSigNum", 4).coerceIn(2, 12),
                detectedTimeSigDen = obj.optInt("detectedTimeSigDen", 4).let { if (it == 8) 8 else 4 },
                detectedSubdivision = obj.optInt("detectedSubdivision", 1).coerceIn(1, 4),
                beatMapPayload = legacyPayload,
                audioFingerprint = obj.optString("audioFingerprint", ""),
                autoBeatMapPayload = autoPayload,
                manualBeatMapPayload = manualPayload,
                manualBeatMapFingerprint = obj.optString("manualBeatMapFingerprint", "")
            )
        }
    }
}

data class RecordingMetadata(
    val fileName: String,
    val customTitle: String = "",
    val linkedSongId: String? = null,
    val linkedSongTitle: String = "",
    val qualityLabel: String = "Estéreo 48 kHz"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fileName", fileName)
        put("customTitle", customTitle)
        if (linkedSongId != null) put("linkedSongId", linkedSongId)
        put("linkedSongTitle", linkedSongTitle)
        put("qualityLabel", qualityLabel)
    }

    companion object {
        fun fromJson(obj: JSONObject): RecordingMetadata {
            return RecordingMetadata(
                fileName = obj.optString("fileName", ""),
                customTitle = obj.optString("customTitle", ""),
                linkedSongId = obj.optString("linkedSongId", "").ifBlank { null },
                linkedSongTitle = obj.optString("linkedSongTitle", ""),
                qualityLabel = obj.optString("qualityLabel", "Estéreo 48 kHz")
            )
        }
    }
}

/**
 * Música do setlist.
 * Regras de domínio:
 * - [vsTrackId] é estritamente manual (só o botão "Vincular VS" do modal de edição preenche).
 * - Metadados começam VAZIOS: [bpm] = null, [timeSignature] = "" e [musicalKey] = "". Nada de 120 BPM,
 *   4/4 ou "Em" de fábrica. Só aparecem quando o músico preenche ou quando o VS vinculado tem .beatmap.
 */
data class SetlistSong(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    /** BPM digitado/ajustado pelo músico; null = não informado (exibe "-- BPM"). */
    val bpm: Float? = null,
    /** Compasso no formato "N/D" (ex.: "6/8"); vazio = não informado. */
    val timeSignature: String = "",
    /** Tom digitado pelo músico (ex.: "G", "Am"); vazio = não informado. */
    val musicalKey: String = "",
    val spotifyUrl: String = "",
    val lyricsAndChords: String = "",
    val vsTrackId: String? = null,
    val linkedRecordingFileName: String? = null,
    val syncedLines: List<SyncedLyricLine> = emptyList(),
    val lyricOffsetSec: Float = 0f,
    val subdivision: Int = 1,
    /** v7.8c: contagem só desta música; null = padrão da banda (backups antigos não têm o campo). */
    val countIn: Boolean? = null,
    /** v7.8c: id de [StageTrackColors.SONG]; vazio = sem cor. */
    val colorTag: String = "",
    /** v7.8d-1: lembrete curto do músico ("capo 2", "entra no refrão"); vazio = sem nota. */
    val note: String = "",
    /** v7.8b-2: fade ao pausar só desta música, em ms ([PauseFade.OPTIONS]); null = Padrão (vale o do modo). */
    val pauseFadeMs: Int? = null
) {
    val hasManualVsLink: Boolean
        get() = !vsTrackId.isNullOrBlank()

    /** BPM manual válido (30–300) ou null. */
    val manualBpm: Float?
        get() = bpm?.takeIf { it in BPM_RANGE }

    /** Numerador do compasso manual, ou null quando não informado. */
    val manualTimeSigNum: Int?
        get() = parseTimeSignature(timeSignature)?.first

    /** Denominador do compasso manual, ou null quando não informado. */
    val manualTimeSigDen: Int?
        get() = parseTimeSignature(timeSignature)?.second

    fun withManualVsLink(trackId: String?): SetlistSong {
        return copy(vsTrackId = trackId?.takeIf { it.isNotBlank() })
    }

    /** VS que alimenta a exibição: só o vinculado manualmente a ESTA música e com .beatmap confiável. */
    private fun linkedBeatMapSource(linkedVs: VsTrackItem?): VsTrackItem? =
        linkedVs?.takeIf { it.id == vsTrackId && it.hasLinkedBeatMap }

    /** BPM para exibir: manual > .beatmap do VS vinculado > null ("-- BPM"). */
    fun displayBpm(linkedVs: VsTrackItem?): Float? =
        manualBpm ?: linkedBeatMapSource(linkedVs)?.detectedBpm

    fun displayBpmLabel(linkedVs: VsTrackItem?): String =
        displayBpm(linkedVs)?.let { String.format(Locale.US, "%d BPM", Math.round(it)) } ?: "-- BPM"

    /** Compasso para exibir: manual > .beatmap do VS vinculado > null (não exibe). */
    fun displayTimeSignature(linkedVs: VsTrackItem?): String? =
        normalizeTimeSignature(timeSignature).ifBlank {
            linkedBeatMapSource(linkedVs)?.let { normalizeTimeSignature("${it.detectedTimeSigNum}/${it.detectedTimeSigDen}") }.orEmpty()
        }.ifBlank { null }

    /** Tom: só quando digitado pelo músico (o .beatmap não carrega tom). */
    fun displayMusicalKey(): String? = musicalKey.trim().ifBlank { null }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("metaSchema", META_SCHEMA_VERSION)
        manualBpm?.let { put("bpm", it.toDouble()) }
        put("timeSignature", normalizeTimeSignature(timeSignature))
        put("musicalKey", musicalKey.trim())
        put("spotifyUrl", spotifyUrl)
        put("lyricsAndChords", lyricsAndChords)
        if (!vsTrackId.isNullOrBlank()) put("vsTrackId", vsTrackId)
        if (!linkedRecordingFileName.isNullOrBlank()) put("linkedRecordingFileName", linkedRecordingFileName)
        val arr = JSONArray()
        syncedLines.forEach { arr.put(it.toJson()) }
        put("syncedLines", arr)
        put("lyricOffsetSec", lyricOffsetSec.toDouble())
        put("subdivision", subdivision)
        countIn?.let { put("countIn", it) }
        if (colorTag.isNotBlank()) put("colorTag", colorTag)
        if (note.isNotBlank()) put("note", note)
        pauseFadeMs?.let { put("pauseFadeMs", it) }
    }

    companion object {
        /** v2 = metadados zerados por padrão (bpm null, compasso e tom vazios). */
        const val META_SCHEMA_VERSION = 2
        val BPM_RANGE = 30f..300f
        /** Valores que o app antigo gravava sozinho em toda música nova. */
        const val LEGACY_DEFAULT_BPM = 120f
        private const val LEGACY_DEFAULT_KEY = "Em"

        /** "6/8", " 3 / 4 " → (6, 8) / (3, 4). Numerador 2–12, denominador 4 ou 8; resto = inválido. */
        fun parseTimeSignature(raw: String?): Pair<Int, Int>? {
            val parts = raw?.split('/')?.map { it.trim() } ?: return null
            if (parts.size != 2) return null
            val num = parts[0].toIntOrNull() ?: return null
            val den = parts[1].toIntOrNull() ?: return null
            if (num !in 2..12 || (den != 4 && den != 8)) return null
            return num to den
        }

        /** Forma canônica "N/D" ou "" quando vazio/inválido. */
        fun normalizeTimeSignature(raw: String?): String =
            parseTimeSignature(raw)?.let { (n, d) -> "$n/$d" }.orEmpty()

        /**
         * @param legacyGenericBpms BPMs que, num registro antigo (sem [META_SCHEMA_VERSION]), indicam valor
         * preenchido automaticamente (120 de fábrica, BPM padrão da banda, BPM copiado do VS) → viram null.
         */
        fun fromJson(obj: JSONObject, legacyGenericBpms: Collection<Float> = listOf(LEGACY_DEFAULT_BPM)): SetlistSong {
            val sArr = obj.optJSONArray("syncedLines")
            val synced = mutableListOf<SyncedLyricLine>()
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    sArr.optJSONObject(i)?.let { synced.add(SyncedLyricLine.fromJson(it)) }
                }
            }
            val isCurrentSchema = obj.optInt("metaSchema", 1) >= META_SCHEMA_VERSION
            val rawBpm = if (obj.has("bpm")) obj.optDouble("bpm", Double.NaN).toFloat() else Float.NaN
            val storedBpm = rawBpm.takeIf { !it.isNaN() && it in BPM_RANGE }
            val bpm: Float?
            val timeSignature: String
            val musicalKey: String
            if (isCurrentSchema) {
                bpm = storedBpm
                timeSignature = normalizeTimeSignature(obj.optString("timeSignature", ""))
                musicalKey = obj.optString("musicalKey", "").trim()
            } else {
                // Migração única dos defaults antigos (120 BPM / 4/4 / Em gravados em toda música).
                bpm = storedBpm?.takeIf { b -> legacyGenericBpms.none { kotlin.math.abs(it - b) < 0.05f } }
                val legacyNum = obj.optInt("timeSigNum", 4)
                val legacyDen = obj.optInt("timeSigDen", 4)
                timeSignature = if (legacyNum == 4 && legacyDen == 4) "" else normalizeTimeSignature("$legacyNum/$legacyDen")
                musicalKey = obj.optString("keySignature", "").trim().takeIf { it != LEGACY_DEFAULT_KEY }.orEmpty()
            }
            return SetlistSong(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title", ""),
                artist = obj.optString("artist", ""),
                bpm = bpm,
                timeSignature = timeSignature,
                musicalKey = musicalKey,
                spotifyUrl = obj.optString("spotifyUrl", ""),
                lyricsAndChords = obj.optString("lyricsAndChords", ""),
                vsTrackId = obj.optString("vsTrackId", "").ifBlank { null },
                linkedRecordingFileName = obj.optString("linkedRecordingFileName", "").ifBlank { null },
                syncedLines = synced,
                lyricOffsetSec = obj.optDouble("lyricOffsetSec", 0.0).toFloat().coerceIn(-10f, 10f),
                subdivision = obj.optInt("subdivision", 1).coerceIn(1, 4),
                countIn = obj.opt("countIn") as? Boolean,
                colorTag = StageTrackColors.clean(obj.optString("colorTag", "")),
                note = SetlistPlan.cleanNote(obj.optString("note", "")),
                pauseFadeMs = PauseFade.clean(obj.opt("pauseFadeMs"))
            )
        }
    }
}

typealias SongItem = SetlistSong

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val logoBase64: String? = null,
    val spotifyPlaylistUrl: String = "",
    val accentFirstBeat: Boolean = false,
    val defaultBpm: Float = 120f,
    val defaultTimeSigNum: Int = 4,
    val defaultTimeSigDen: Int = 4,
    val clickVolume: Float = 0.85f,
    val clickRouting: Int = 2,
    val vsVolume: Float = 0.85f,
    val vsRouting: Int = 2,
    val syncLinkEnabled: Boolean = true,
    val countInEnabled: Boolean = false,
    val songs: List<SetlistSong> = emptyList(),
    val vsLibrary: List<VsTrackItem> = emptyList()
) {
    /**
     * Vincula ou desvincula manualmente um VS a uma música do setlist.
     * Nunca realiza vínculo automático por nome; aceita apenas IDs presentes na [vsLibrary] da banda.
     */
    fun linkVsTrackManually(songId: String, vsTrackId: String?): BandProfile {
        val validTrackId = vsTrackId
            ?.takeIf { candidateId -> candidateId.isNotBlank() && vsLibrary.any { it.id == candidateId } }
        return copy(
            songs = songs.map { song ->
                if (song.id == songId) song.withManualVsLink(validTrackId) else song
            }
        )
    }

    fun unlinkVsTrack(songId: String): BandProfile = linkVsTrackManually(songId, null)

    /**
     * Remove referências órfãs caso um VS tenha sido excluído da biblioteca,
     * sem nunca criar vínculos novos automaticamente.
     */
    fun sanitizeManualVsLinks(): BandProfile {
        val validIds = vsLibrary.map { it.id }.toSet()
        return copy(
            songs = songs.map { song ->
                val currentId = song.vsTrackId
                if (currentId != null && currentId !in validIds) {
                    song.copy(vsTrackId = null)
                } else {
                    song
                }
            }
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        if (logoBase64 != null) put("logoBase64", logoBase64)
        put("spotifyPlaylistUrl", spotifyPlaylistUrl)

        put("accentFirstBeat", accentFirstBeat)
        put("defaultBpm", defaultBpm.toDouble())
        put("defaultTimeSigNum", defaultTimeSigNum)
        put("defaultTimeSigDen", defaultTimeSigDen)
        put("clickVolume", clickVolume.toDouble())
        put("clickRouting", clickRouting)
        put("vsVolume", vsVolume.toDouble())
        put("vsRouting", vsRouting)
        put("syncLinkEnabled", syncLinkEnabled)
        put("countInEnabled", countInEnabled)

        val sArr = JSONArray()
        songs.forEach { sArr.put(it.toJson()) }
        put("songs", sArr)

        val vArr = JSONArray()
        vsLibrary.forEach { vArr.put(it.toJson()) }
        put("vsLibrary", vArr)
    }

    companion object {
        fun fromJson(obj: JSONObject): BandProfile {
            val vsList = mutableListOf<VsTrackItem>()
            val vArr = obj.optJSONArray("vsLibrary")
            if (vArr != null) {
                for (i in 0 until vArr.length()) {
                    vArr.optJSONObject(i)?.let { vsList.add(VsTrackItem.fromJson(it)) }
                }
            }

            val bandDefaultBpm = obj.optDouble("defaultBpm", 120.0).toFloat().coerceIn(30f, 300f)
            val vsBpmById = vsList.associate { it.id to it.detectedBpm }
            val songsList = mutableListOf<SetlistSong>()
            val sArr = obj.optJSONArray("songs")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    sArr.optJSONObject(i)?.let { songObj ->
                        // Migração: BPM antigo igual ao de fábrica, ao padrão da banda ou ao copiado do VS = automático.
                        val linkedVsBpm = vsBpmById[songObj.optString("vsTrackId", "")]
                        val generic = listOfNotNull(SetlistSong.LEGACY_DEFAULT_BPM, bandDefaultBpm, linkedVsBpm?.takeIf { it > 0f })
                        songsList.add(SetlistSong.fromJson(songObj, generic))
                    }
                }
            }

            val validVsIds = vsList.map { it.id }.toSet()
            val sanitizedSongs = songsList.map { song ->
                if (song.vsTrackId != null && song.vsTrackId !in validVsIds) {
                    song.copy(vsTrackId = null)
                } else {
                    song
                }
            }

            return BandProfile(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", ""),
                logoBase64 = obj.optString("logoBase64", "").ifBlank { null },
                spotifyPlaylistUrl = obj.optString("spotifyPlaylistUrl", ""),
                accentFirstBeat = obj.optBoolean("accentFirstBeat", false),
                defaultBpm = bandDefaultBpm,
                defaultTimeSigNum = obj.optInt("defaultTimeSigNum", 4).coerceIn(2, 12),
                defaultTimeSigDen = obj.optInt("defaultTimeSigDen", 4).let { if (it == 8) 8 else 4 },
                clickVolume = obj.optDouble("clickVolume", 0.85).toFloat().coerceIn(0f, 1.3f),
                clickRouting = obj.optInt("clickRouting", 2),
                vsVolume = obj.optDouble("vsVolume", 0.85).toFloat().coerceIn(0f, 1.3f),
                vsRouting = obj.optInt("vsRouting", 2),
                syncLinkEnabled = obj.optBoolean("syncLinkEnabled", true),
                countInEnabled = obj.optBoolean("countInEnabled", false),
                songs = sanitizedSongs,
                vsLibrary = vsList
            )
        }
    }
}

data class StageWorkspace(
    val profile: MusicianProfile = MusicianProfile(),
    val bands: List<BandProfile> = emptyList(),
    val activeBandId: String = "",
    val activeSongId: String? = null,
    val recordingsMeta: List<RecordingMetadata> = emptyList(),
    val mixerState: MixerState = MixerState(),
    /** v7.8b-2: fade ao pausar no Palco e no Estúdio. */
    val pauseFade: PauseFadeModes = PauseFadeModes()
) {
    fun linkVsTrackManually(bandId: String, songId: String, vsTrackId: String?): StageWorkspace {
        return copy(
            bands = bands.map { band ->
                if (band.id == bandId) band.linkVsTrackManually(songId, vsTrackId) else band
            }
        )
    }

    fun toJsonString(): String = JSONObject().apply {
        put("version", 12)
        put("profile", profile.toJson())
        put("mixerState", mixerState.toJson())
        put("pauseFade", pauseFade.toJson())
        val bArr = JSONArray()
        bands.forEach { bArr.put(it.toJson()) }
        put("bands", bArr)
        put("activeBandId", activeBandId)
        if (activeSongId != null) put("activeSongId", activeSongId)

        val rArr = JSONArray()
        recordingsMeta.forEach { rArr.put(it.toJson()) }
        put("recordingsMeta", rArr)
    }.toString(2)

    /**
     * Re-vincula automaticamente apenas os caminhos físicos de arquivos VS que mudaram
     * após reinstalação/backup, preservando os vínculos manuais existentes sem criar novos.
     */
    fun relinkMissingFiles(context: Context): StageWorkspace {
        val candidateDirs = buildList {
            add(File(context.filesDir, "vs_cache"))
            context.getExternalFilesDir(null)?.let { add(it) }
            add(context.filesDir)
            @Suppress("DEPRECATION")
            val pubRoot = Environment.getExternalStorageDirectory()
            if (pubRoot != null && pubRoot.exists()) {
                add(File(pubRoot, "Music"))
                add(File(pubRoot, "Download"))
                add(File(pubRoot, "Documents"))
                add(File(pubRoot, "StageReaper"))
            }
        }.filter { it.exists() && it.isDirectory }.distinctBy { it.absolutePath }

        val supportedExts = setOf("pcm", "wav", "mp3", "m4a", "ogg", "flac")
        val indexedFiles = mutableListOf<File>()
        candidateDirs.forEach { dir ->
            runCatching {
                dir.walkTopDown().maxDepth(3).forEach { f ->
                    if (f.isFile && f.extension.lowercase() in supportedExts) {
                        indexedFiles.add(f)
                    }
                }
            }
        }

        val updatedBands = bands.map { band ->
            val updatedVs = band.vsLibrary.map { vs ->
                val currentFile = File(vs.filePath)
                if (vs.filePath.isNotBlank() && currentFile.exists() && currentFile.canRead()) {
                    vs
                } else {
                    val targetName = vs.originalFileName.ifBlank { currentFile.name }
                    val cleanTitle = vs.title.trim().lowercase()
                    val matched = indexedFiles.firstOrNull { f ->
                        (targetName.isNotBlank() && f.name.equals(targetName, ignoreCase = true)) ||
                            (cleanTitle.isNotBlank() && f.nameWithoutExtension.equals(cleanTitle, ignoreCase = true)) ||
                            f.name.equals("${vs.id}.pcm", ignoreCase = true)
                    } ?: StageStudioExtensions.findBestStrictMatch(
                        queryTitle = vs.title,
                        candidates = indexedFiles,
                        titleSelector = { it.nameWithoutExtension },
                        minSimilarity = 0.85f
                    )

                    if (matched != null) {
                        vs.copy(filePath = matched.absolutePath, originalFileName = matched.name)
                    } else {
                        vs
                    }
                }
            }
            band.copy(vsLibrary = updatedVs).sanitizeManualVsLinks()
        }

        return copy(bands = updatedBands)
    }

    companion object {
        fun fromJsonString(raw: String?): StageWorkspace {
            if (raw.isNullOrBlank()) return createEmpty()
            return try {
                val obj = JSONObject(raw)
                val profile = MusicianProfile.fromJson(obj.optJSONObject("profile"))
                val mixerState = MixerState.fromJson(obj.optJSONObject("mixerState"))
                val bandsList = mutableListOf<BandProfile>()
                val bArr = obj.optJSONArray("bands")
                if (bArr != null) {
                    for (i in 0 until bArr.length()) {
                        bArr.optJSONObject(i)?.let { bandsList.add(BandProfile.fromJson(it)) }
                    }
                }

                val validActiveId = if (bandsList.isEmpty()) {
                    ""
                } else {
                    obj.optString("activeBandId", bandsList.first().id)
                        .takeIf { id -> bandsList.any { it.id == id } } ?: bandsList.first().id
                }

                val rArr = obj.optJSONArray("recordingsMeta")
                val rList = mutableListOf<RecordingMetadata>()
                if (rArr != null) {
                    for (i in 0 until rArr.length()) {
                        rArr.optJSONObject(i)?.let { rList.add(RecordingMetadata.fromJson(it)) }
                    }
                }

                StageWorkspace(
                    profile = profile,
                    bands = bandsList,
                    activeBandId = validActiveId,
                    activeSongId = obj.optString("activeSongId", "").ifBlank { null },
                    recordingsMeta = rList,
                    mixerState = mixerState,
                    pauseFade = PauseFadeModes.fromJson(obj.optJSONObject("pauseFade"))
                )
            } catch (_: Exception) {
                createEmpty()
            }
        }

        fun createEmpty(): StageWorkspace = StageWorkspace()
    }
}
