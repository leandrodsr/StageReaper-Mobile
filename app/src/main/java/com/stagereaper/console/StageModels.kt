package com.stagereaper.console

import android.content.Context
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class MusicianProfile(
    val name: String = "",
    val instrument: String = "",
    val tuningNotes: String = "",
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
                name = obj.optString("name", ""),
                instrument = obj.optString("instrument", ""),
                tuningNotes = obj.optString("tuningNotes", ""),
                photoBase64 = obj.optString("photoBase64", "").ifBlank { null }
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
                activePreset = obj.optString("activePreset", "Flat / Neutro").ifBlank { "Flat / Neutro" },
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
    val beatMapPayload: String = ""
) {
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
    }

    companion object {
        fun fromJson(obj: JSONObject): VsTrackItem {
            val rawPath = obj.optString("filePath", "")
            val rawOrigName = obj.optString("originalFileName", "").ifBlank {
                rawPath.substringAfterLast('/').substringBefore('?')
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
                beatMapPayload = obj.optString("beatMapPayload", "")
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
 * Regra de domínio: [vsTrackId] é estritamente manual (nunca preenchido automaticamente).
 */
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
    val linkedRecordingFileName: String? = null,
    val syncedLines: List<SyncedLyricLine> = emptyList(),
    val lyricOffsetSec: Float = 0f,
    val subdivision: Int = 1
) {
    val hasManualVsLink: Boolean
        get() = !vsTrackId.isNullOrBlank()

    fun withManualVsLink(trackId: String?): SetlistSong {
        return copy(vsTrackId = trackId?.takeIf { it.isNotBlank() })
    }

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
        if (!vsTrackId.isNullOrBlank()) put("vsTrackId", vsTrackId)
        if (!linkedRecordingFileName.isNullOrBlank()) put("linkedRecordingFileName", linkedRecordingFileName)
        val arr = JSONArray()
        syncedLines.forEach { arr.put(it.toJson()) }
        put("syncedLines", arr)
        put("lyricOffsetSec", lyricOffsetSec.toDouble())
        put("subdivision", subdivision)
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
                title = obj.optString("title", ""),
                artist = obj.optString("artist", ""),
                bpm = obj.optDouble("bpm", 120.0).toFloat().coerceIn(30f, 300f),
                timeSigNum = obj.optInt("timeSigNum", 4).coerceIn(2, 12),
                timeSigDen = obj.optInt("timeSigDen", 4).let { if (it == 8) 8 else 4 },
                keySignature = obj.optString("keySignature", "Em"),
                spotifyUrl = obj.optString("spotifyUrl", ""),
                lyricsAndChords = obj.optString("lyricsAndChords", ""),
                vsTrackId = obj.optString("vsTrackId", "").ifBlank { null },
                linkedRecordingFileName = obj.optString("linkedRecordingFileName", "").ifBlank { null },
                syncedLines = synced,
                lyricOffsetSec = obj.optDouble("lyricOffsetSec", 0.0).toFloat().coerceIn(-10f, 10f),
                subdivision = obj.optInt("subdivision", 1).coerceIn(1, 4)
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
                defaultBpm = obj.optDouble("defaultBpm", 120.0).toFloat().coerceIn(30f, 300f),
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
    val mixerState: MixerState = MixerState()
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
                    mixerState = mixerState
                )
            } catch (_: Exception) {
                createEmpty()
            }
        }

        fun createEmpty(): StageWorkspace = StageWorkspace()
    }
}
