package com.stagereaper.console

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MusicianProfile(
    val name: String = "Leandro",
    val instrument: String = "Bateria",
    val tuningNotes: String = "Caixa G3 (196 Hz) • Bumbo 60 Hz • Surdo 85 Hz",
    val photoBase64: String? = null
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("instrument", instrument)
        put("tuningNotes", tuningNotes)
        if (photoBase64 != null) put("photoBase64", photoBase64)
    }

    companion object {
        fun fromJson(obj: JSONObject?): MusicianProfile {
            if (obj == null) return MusicianProfile()
            return MusicianProfile(
                name = obj.optString("name", "Leandro").ifBlank { "Leandro" },
                instrument = obj.optString("instrument", "Bateria").ifBlank { "Bateria" },
                tuningNotes = obj.optString("tuningNotes", "Caixa G3 (196 Hz) • Bumbo 60 Hz"),
                photoBase64 = obj.optString("photoBase64", "").ifBlank { null }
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

data class VsTrackItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val filePath: String,
    val durationSec: Float = 0f,
    val sampleRate: Int = 48000,
    val formatInfo: String = "WAV/PCM"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("filePath", filePath)
        put("durationSec", durationSec.toDouble())
        put("sampleRate", sampleRate)
        put("formatInfo", formatInfo)
    }

    companion object {
        fun fromJson(obj: JSONObject): VsTrackItem {
            return VsTrackItem(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title", "Faixa VS"),
                filePath = obj.optString("filePath", ""),
                durationSec = obj.optDouble("durationSec", 0.0).toFloat(),
                sampleRate = obj.optInt("sampleRate", 48000),
                formatInfo = obj.optString("formatInfo", "WAV/PCM")
            )
        }
    }
}

data class RecordingMetadata(
    val fileName: String,
    val customTitle: String = "",
    val linkedSongId: String? = null,
    val linkedSongTitle: String = "",
    val qualityLabel: String = "Show 16-bit"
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
                qualityLabel = obj.optString("qualityLabel", "Show 16-bit")
            )
        }
    }
}

data class SetlistSong(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    val bpm: Float = 120f,
    val timeSigNum: Int = 4,
    val timeSigDen: Int = 4,
    val keySignature: String = "Em",
    val spotifyUrl: String = "",
    val lyricsAndChords: String = "",
    val vsTrackId: String? = null,
    val syncedLines: List<SyncedLyricLine> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("bpm", bpm.toDouble())
        put("timeSigNum", timeSigNum)
        put("timeSigDen", timeSigDen)
        put("keySignature", keySignature)
        put("spotifyUrl", spotifyUrl)
        put("lyricsAndChords", lyricsAndChords)
        if (vsTrackId != null) put("vsTrackId", vsTrackId)
        val arr = JSONArray()
        syncedLines.forEach { arr.put(it.toJson()) }
        put("syncedLines", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): SetlistSong {
            val sArr = obj.optJSONArray("syncedLines")
            val synced = mutableListOf<SyncedLyricLine>()
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    sArr.optJSONObject(i)?.let { synced.add(SyncedLyricLine.fromJson(it)) }
                }
            }
            return SetlistSong(
                id = obj.optString("id", UUID.randomUUID().toString()),
                title = obj.optString("title", "Música sem título"),
                artist = obj.optString("artist", ""),
                bpm = obj.optDouble("bpm", 120.0).toFloat(),
                timeSigNum = obj.optInt("timeSigNum", 4),
                timeSigDen = obj.optInt("timeSigDen", 4),
                keySignature = obj.optString("keySignature", "Em"),
                spotifyUrl = obj.optString("spotifyUrl", ""),
                lyricsAndChords = obj.optString("lyricsAndChords", ""),
                vsTrackId = obj.optString("vsTrackId", "").ifBlank { null },
                syncedLines = synced
            )
        }
    }
}

typealias SongItem = SetlistSong

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val songs: List<SetlistSong> = emptyList(),
    val vsLibrary: List<VsTrackItem> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        val sArr = JSONArray()
        songs.forEach { sArr.put(it.toJson()) }
        put("songs", sArr)

        val vArr = JSONArray()
        vsLibrary.forEach { vArr.put(it.toJson()) }
        put("vsLibrary", vArr)
    }

    companion object {
        fun fromJson(obj: JSONObject): BandProfile {
            val songsList = mutableListOf<SetlistSong>()
            val sArr = obj.optJSONArray("songs")
            if (sArr != null) {
                for (i in 0 until sArr.length()) {
                    sArr.optJSONObject(i)?.let { songsList.add(SetlistSong.fromJson(it)) }
                }
            }

            val vsList = mutableListOf<VsTrackItem>()
            val vArr = obj.optJSONArray("vsLibrary")
            if (vArr != null) {
                for (i in 0 until vArr.length()) {
                    vArr.optJSONObject(i)?.let { vsList.add(VsTrackItem.fromJson(it)) }
                }
            }

            return BandProfile(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Minha Banda"),
                songs = songsList,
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
    val recordingsMeta: List<RecordingMetadata> = emptyList()
) {
    fun toJsonString(): String = JSONObject().apply {
        put("version", 3)
        put("profile", profile.toJson())
        val bArr = JSONArray()
        bands.forEach { bArr.put(it.toJson()) }
        put("bands", bArr)
        put("activeBandId", activeBandId)
        if (activeSongId != null) put("activeSongId", activeSongId)

        val rArr = JSONArray()
        recordingsMeta.forEach { rArr.put(it.toJson()) }
        put("recordingsMeta", rArr)
    }.toString(2)

    companion object {
        fun fromJsonString(raw: String?): StageWorkspace {
            if (raw.isNullOrBlank()) return createDefault()
            return try {
                val obj = JSONObject(raw)
                val profile = MusicianProfile.fromJson(obj.optJSONObject("profile"))
                val bandsList = mutableListOf<BandProfile>()
                val bArr = obj.optJSONArray("bands")
                if (bArr != null) {
                    for (i in 0 until bArr.length()) {
                        bArr.optJSONObject(i)?.let { bandsList.add(BandProfile.fromJson(it)) }
                    }
                }
                if (bandsList.isEmpty()) return createDefault()

                val activeId = obj.optString("activeBandId", bandsList.first().id)
                    .takeIf { id -> bandsList.any { it.id == id } } ?: bandsList.first().id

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
                    activeBandId = activeId,
                    activeSongId = obj.optString("activeSongId", "").ifBlank { null },
                    recordingsMeta = rList
                )
            } catch (_: Exception) {
                createDefault()
            }
        }

        fun createDefault(): StageWorkspace {
            val defaultSong = SetlistSong(
                title = "Torre de Paineira",
                artist = "Pietá Noir",
                bpm = 112f,
                timeSigNum = 4,
                timeSigDen = 4,
                keySignature = "Em",
                lyricsAndChords = "[Intro - Bateria & Teclado]\nEm  C  G  D\n\n[Verso 1]\nNas raízes antigas onde o vento soprou...\nCada galho guarda a história que o tempo deixou.\n\n[Refrão]\nEm cada folha, uma alma reina!\nEcos do vale chamam pelo nome!"
            )
            val pieta = BandProfile(
                name = "Pietá Noir",
                songs = listOf(defaultSong)
            )
            return StageWorkspace(
                profile = MusicianProfile(),
                bands = listOf(pieta),
                activeBandId = pieta.id,
                activeSongId = defaultSong.id
            )
        }
    }
}
