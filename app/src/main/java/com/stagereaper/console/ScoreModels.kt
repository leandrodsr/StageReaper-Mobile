package com.stagereaper.console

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
    val fineOffsetMs: Int = 0
) {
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
                fineOffsetMs = obj.optInt("fineOffsetMs", 0).coerceIn(-FINE_OFFSET_LIMIT_MS, FINE_OFFSET_LIMIT_MS)
            )
        }
    }
}

enum class StudioScoreFormat(val wireName: String, val label: String) {
    GUITAR_PRO("guitarpro", "Guitar Pro"),
    MUSICXML("musicxml", "MusicXML");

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

/** Chave tripla de áudio do Estúdio. SYNTH e MISTO entram na Etapa 7.2. */
enum class StudioAudioMode(val label: String, val availableNow: Boolean) {
    SYNTH("SYNTH", false),
    VS("VS", true),
    MIXED("MISTO", false)
}
