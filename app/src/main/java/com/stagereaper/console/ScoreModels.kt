package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject

/**
 * v7.0 Estúdio — metadados do projeto de partitura de UMA música do Setlist.
 *
 * Fica em `filesDir/studio/<songId>/score.meta.json`, ao lado do arquivo-fonte importado (preservado sem
 * alteração). O VS e o `.beatmap` NÃO são copiados: o Estúdio lê os já vinculados à música no Setlist.
 */
data class StudioScoreMeta(
    val songId: String,
    /** Nome do arquivo-fonte salvo na pasta do projeto (ex.: "source.gp5"). */
    val sourceFileName: String,
    /** Nome original escolhido pelo músico (exibição). */
    val originalFileName: String = "",
    val format: StudioScoreFormat = StudioScoreFormat.GUITAR_PRO,
    val title: String = "",
    val artist: String = "",
    val importedAtMs: Long = System.currentTimeMillis(),
    /** Índice (alphaTab) da faixa exibida no visor. */
    val displayedTrackIndex: Int = 0,
    /**
     * Deslocamento da partitura em compassos do VS: 0 = compasso 1 da partitura no Tempo 1 do `.beatmap`.
     * Positivo = a partitura começa N compassos DEPOIS do Tempo 1 (intro do VS sem partitura).
     */
    val barOffset: Int = 0,
    /** Ajuste fino (ms) somado a todos os sync points: positivo = o cursor anda mais tarde. */
    val fineOffsetMs: Int = 0,
    /** Mixer do Estúdio (índices de faixa do alphaTab). */
    val mutedTracks: Set<Int> = emptySet(),
    val soloTracks: Set<Int> = emptySet(),
    /** v7.3: volume de cada faixa no synth (0–100%; ausente = 100%). */
    val trackVolumes: Map<Int, Float> = emptyMap(),
    /** Última chave de áudio usada nesta música. */
    val audioMode: StudioAudioMode = StudioAudioMode.VS,
    /** v7.3: pistas criadas à mão pelo "+ Nova Pista" (só essas podem ser excluídas na Central). */
    val manualTracks: Set<Int> = emptySet(),
    /**
     * V7.5 (S25 G5): deslocamento com que a partitura nasceu (transcrição: −1 com anacruse; importação com compasso
     * de anacruse: −1). "Zerar deslocamentos" volta para ele — 0 tirava a anacruse da conta e a partitura inteira
     * andava 1 compasso. null = projeto antigo (volta para 0, como antes).
     */
    val originalBarOffset: Int? = null
) {
    /** V7.5 (S25 G5): "Zerar deslocamentos" = deslocamento de nascença + ajuste fino zerado. */
    fun withOffsetsReset(): StudioScoreMeta = copy(barOffset = originalBarOffset ?: 0, fineOffsetMs = 0)

    /**
     * v7.8.5-1: volta ao original da IA, com [trackCount] pistas. Solo ou mudo numa pista que não existe mais calaria o
     * resto; sincronia, volumes e as pistas manuais (para o Desfazer) ficam.
     */
    fun forAiOriginal(trackCount: Int): StudioScoreMeta = copy(
        displayedTrackIndex = displayedTrackIndex.takeIf { it < trackCount } ?: 0,
        mutedTracks = mutedTracks.filterTo(LinkedHashSet()) { it < trackCount },
        soloTracks = soloTracks.filterTo(LinkedHashSet()) { it < trackCount }
    )

    /** A faixa soa? (Solo tem prioridade sobre Mute, como no Songsterr/Guitar Pro.) */
    fun isTrackAudible(index: Int): Boolean =
        if (soloTracks.isNotEmpty()) index in soloTracks else index !in mutedTracks

    /** v7.3: volume da faixa no synth (0..1). */
    fun trackVolume(index: Int): Float = (trackVolumes[index] ?: 1f).coerceIn(0f, 1f)

    fun toJson(): JSONObject = JSONObject().apply {
        put("schema", SCHEMA)
        put("version", VERSION)
        put("songId", songId)
        put("sourceFileName", sourceFileName)
        put("originalFileName", originalFileName)
        put("format", format.wireName)
        put("title", title)
        put("artist", artist)
        put("importedAtMs", importedAtMs)
        put("displayedTrackIndex", displayedTrackIndex)
        put("barOffset", barOffset)
        put("fineOffsetMs", fineOffsetMs)
        put("mutedTracks", JSONArray(mutedTracks.sorted()))
        put("soloTracks", JSONArray(soloTracks.sorted()))
        put("trackVolumes", JSONObject().apply { trackVolumes.toSortedMap().forEach { (k, v) -> put(k.toString(), v.toDouble()) } })
        put("audioMode", audioMode.name)
        put("manualTracks", JSONArray(manualTracks.sorted()))
        originalBarOffset?.let { put("originalBarOffset", it) }
    }

    companion object {
        const val SCHEMA = "stagereaper.studio.meta"
        const val VERSION = 1
        const val BAR_OFFSET_LIMIT = 64
        const val FINE_OFFSET_LIMIT_MS = 2000

        fun fromJson(obj: JSONObject): StudioScoreMeta? {
            val songId = obj.optString("songId", "")
            val source = obj.optString("sourceFileName", "")
            if (songId.isBlank() || source.isBlank()) return null
            return StudioScoreMeta(
                songId = songId,
                sourceFileName = source,
                originalFileName = obj.optString("originalFileName", source),
                format = StudioScoreFormat.fromWire(obj.optString("format", "")),
                title = obj.optString("title", ""),
                artist = obj.optString("artist", ""),
                importedAtMs = obj.optLong("importedAtMs", 0L),
                displayedTrackIndex = obj.optInt("displayedTrackIndex", 0).coerceAtLeast(0),
                barOffset = obj.optInt("barOffset", 0).coerceIn(-BAR_OFFSET_LIMIT, BAR_OFFSET_LIMIT),
                fineOffsetMs = obj.optInt("fineOffsetMs", 0).coerceIn(-FINE_OFFSET_LIMIT_MS, FINE_OFFSET_LIMIT_MS),
                mutedTracks = intSet(obj.optJSONArray("mutedTracks")),
                soloTracks = intSet(obj.optJSONArray("soloTracks")),
                trackVolumes = volumes(obj.optJSONObject("trackVolumes")),
                audioMode = StudioAudioMode.entries.firstOrNull { it.name == obj.optString("audioMode", "") }
                    ?: StudioAudioMode.VS,
                manualTracks = intSet(obj.optJSONArray("manualTracks")),
                originalBarOffset = if (obj.has("originalBarOffset"))
                    obj.optInt("originalBarOffset", 0).coerceIn(-BAR_OFFSET_LIMIT, BAR_OFFSET_LIMIT) else null
            )
        }

        private fun volumes(o: JSONObject?): Map<Int, Float> {
            if (o == null) return emptyMap()
            val out = LinkedHashMap<Int, Float>()
            for (k in o.keys()) {
                val i = k.toIntOrNull() ?: continue
                val v = o.optDouble(k, 1.0).toFloat()
                if (i in 0..255 && v.isFinite()) out[i] = v.coerceIn(0f, 1f)
            }
            return out
        }

        private fun intSet(arr: JSONArray?): Set<Int> {
            if (arr == null) return emptySet()
            val out = LinkedHashSet<Int>()
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v in 0..255) out.add(v)
            }
            return out
        }
    }
}

enum class StudioScoreFormat(val wireName: String, val label: String) {
    GUITAR_PRO("guitarpro", "Guitar Pro"),
    MUSICXML("musicxml", "MusicXML"),
    MIDI("midi", "MIDI"),
    /** v7.4: partitura gerada pela transcrição offline (VS, stems ou separador neural). */
    TRANSCRIPTION("transcricao", "Transcrição");

    companion object {
        fun fromWire(value: String?): StudioScoreFormat =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: GUITAR_PRO

        /** Formato pela extensão do arquivo; null = não suportado nesta etapa. */
        fun fromExtension(ext: String): StudioScoreFormat? = when (ext.lowercase()) {
            "gp3", "gp4", "gp5", "gpx", "gp" -> GUITAR_PRO
            "musicxml", "mxl", "xml" -> MUSICXML
            else -> null
        }

        val SUPPORTED_EXTENSIONS = listOf("gp3", "gp4", "gp5", "gpx", "gp", "musicxml", "mxl", "xml")
    }
}

/** Chave tripla de áudio do Estúdio. */
enum class StudioAudioMode(val label: String, val usesSynth: Boolean, val usesVs: Boolean) {
    SYNTH("SYNTH", true, false),
    VS("VS", false, true),
    MIXED("MISTO", true, true)
}

/** Velocidades de estudo (sem alterar o tom). */
enum class StudioSpeed(val rate: Float, val label: String) {
    S50(0.50f, "50%"),
    S75(0.75f, "75%"),
    S85(0.85f, "85%"),
    S100(1.00f, "100%")
}
