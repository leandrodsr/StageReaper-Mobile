package com.stagereaper.console

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.view.KeyEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class SavedVsTrack(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val fileName: String,
    val addedAtMillis: Long = System.currentTimeMillis()
)

data class SongLinkConfig(
    val songId: String,
    val linkEnabled: Boolean = false,
    val savedVsId: String = "",
    val timeSigNumerator: Int = 4,
    val timeSigDenominator: Int = 4,
    val mixerPresetIndex: Int = 0
)

data class TimeSignatureOption(
    val label: String,
    val numerator: Int,
    val denominator: Int,
    val category: String
)

data class MixerPresetOption(
    val name: String,
    val trimDb: Float,
    val hpfEnabled: Boolean,
    val hpfHz: Float,
    val gateEnabled: Boolean,
    val gateThreshDb: Float,
    val compEnabled: Boolean,
    val compThreshDb: Float,
    val compRatio: Float,
    val compMakeupDb: Float
)

object StageStudioExtensions {
    private const val PREFS_EXT = "stagereaper_v2_extensions"
    private const val KEY_VS_LIST = "saved_vs_library_json"
    private const val KEY_SONG_LINKS = "song_links_map_json"

    val TIME_SIGNATURES: List<TimeSignatureOption> = listOf(
        TimeSignatureOption("4/4", 4, 4, "Padrão"),
        TimeSignatureOption("3/4", 3, 4, "Padrão"),
        TimeSignatureOption("2/4", 2, 4, "Padrão"),
        TimeSignatureOption("6/8", 6, 8, "Composto"),
        TimeSignatureOption("12/8", 12, 8, "Composto"),
        TimeSignatureOption("9/8", 9, 8, "Composto"),
        TimeSignatureOption("5/4", 5, 4, "Ímpar"),
        TimeSignatureOption("7/4", 7, 4, "Ímpar"),
        TimeSignatureOption("5/8", 5, 8, "Ímpar"),
        TimeSignatureOption("7/8", 7, 8, "Ímpar"),
        TimeSignatureOption("2/3", 2, 3, "Irracional"),
        TimeSignatureOption("2/5", 2, 5, "Irracional"),
        TimeSignatureOption("2/6", 2, 6, "Irracional"),
        TimeSignatureOption("4/5", 4, 5, "Irracional")
    )

    val MIXER_PRESETS: List<MixerPresetOption> = listOf(
        MixerPresetOption(
            name = "USB Limpo (Joyo / XR12)",
            trimDb = 0f,
            hpfEnabled = true,
            hpfHz = 60f,
            gateEnabled = false,
            gateThreshDb = -50f,
            compEnabled = false,
            compThreshDb = -16f,
            compRatio = 2.5f,
            compMakeupDb = 0f
        ),
        MixerPresetOption(
            name = "Bateria Acústica (Palco/Ensaio)",
            trimDb = -3f,
            hpfEnabled = true,
            hpfHz = 45f,
            gateEnabled = true,
            gateThreshDb = -42f,
            compEnabled = true,
            compThreshDb = -14f,
            compRatio = 4.0f,
            compMakeupDb = 2.5f
        ),
        MixerPresetOption(
            name = "Microfone Celular (Ensaio Geral)",
            trimDb = 2f,
            hpfEnabled = true,
            hpfHz = 95f,
            gateEnabled = true,
            gateThreshDb = -46f,
            compEnabled = true,
            compThreshDb = -18f,
            compRatio = 3.5f,
            compMakeupDb = 3.0f
        ),
        MixerPresetOption(
            name = "Voz & Violão",
            trimDb = 1.5f,
            hpfEnabled = true,
            hpfHz = 100f,
            gateEnabled = true,
            gateThreshDb = -48f,
            compEnabled = true,
            compThreshDb = -16f,
            compRatio = 3.0f,
            compMakeupDb = 2.0f
        )
    )

    // ==================== BIBLIOTECA PERSISTENTE DE VS ====================
    fun getVsDir(context: Context): File {
        val dir = File(context.filesDir, "vs_library")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun loadVsLibrary(context: Context): List<SavedVsTrack> {
        val raw = context.getSharedPreferences(PREFS_EXT, Context.MODE_PRIVATE)
            .getString(KEY_VS_LIST, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val fileName = o.optString("fileName", "")
                    if (fileName.isNotEmpty() && File(getVsDir(context), fileName).exists()) {
                        add(
                            SavedVsTrack(
                                id = o.optString("id", UUID.randomUUID().toString()),
                                title = o.optString("title", "VS"),
                                fileName = fileName,
                                addedAtMillis = o.optLong("addedAtMillis", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveVsLibrary(context: Context, list: List<SavedVsTrack>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("fileName", item.fileName)
                put("addedAtMillis", item.addedAtMillis)
            })
        }
        context.getSharedPreferences(PREFS_EXT, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VS_LIST, arr.toString())
            .apply()
    }

    fun importUriToVsLibrary(context: Context, uri: Uri): SavedVsTrack? {
        return try {
            val displayName = resolveDisplayName(context, uri)
            val ext = displayName.substringAfterLast('.', "wav")
            val cleanTitle = displayName.substringBeforeLast('.').ifBlank { "VS_${System.currentTimeMillis()}" }
            val internalFileName = "vs_${UUID.randomUUID()}.$ext"
            val destFile = File(getVsDir(context), internalFileName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val track = SavedVsTrack(title = cleanTitle, fileName = internalFileName)
            val current = loadVsLibrary(context)
            saveVsLibrary(context, listOf(track) + current)
            track
        } catch (_: Throwable) {
            null
        }
    }

    fun importRecordedFileToVsLibrary(context: Context, sourceWav: File, customTitle: String): SavedVsTrack? {
        return try {
            if (!sourceWav.exists()) return null
            val internalFileName = "vs_rec_${UUID.randomUUID()}.wav"
            val destFile = File(getVsDir(context), internalFileName)
            sourceWav.copyTo(destFile, overwrite = true)
            val track = SavedVsTrack(
                title = customTitle.ifBlank { sourceWav.nameWithoutExtension },
                fileName = internalFileName
            )
            val current = loadVsLibrary(context)
            saveVsLibrary(context, listOf(track) + current)
            track
        } catch (_: Throwable) {
            null
        }
    }

    fun deleteVsTrack(context: Context, id: String) {
        val current = loadVsLibrary(context)
        val target = current.find { it.id == id }
        if (target != null) {
            File(getVsDir(context), target.fileName).delete()
        }
        saveVsLibrary(context, current.filterNot { it.id == id })
    }

    fun getVsFile(context: Context, track: SavedVsTrack): File {
        return File(getVsDir(context), track.fileName)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        var name = "VS_Track.wav"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val found = cursor.getString(idx)
                    if (!found.isNullOrBlank()) name = found
                }
            }
        } catch (_: Throwable) {
        }
        return name
    }

    // ==================== VÍNCULOS OPCIONAIS POR MÚSICA ====================
    fun getSongLinkConfig(context: Context, songId: String): SongLinkConfig {
        val raw = context.getSharedPreferences(PREFS_EXT, Context.MODE_PRIVATE)
            .getString(KEY_SONG_LINKS, null) ?: return SongLinkConfig(songId)
        return try {
            val root = JSONObject(raw)
            if (!root.has(songId)) return SongLinkConfig(songId)
            val o = root.getJSONObject(songId)
            SongLinkConfig(
                songId = songId,
                linkEnabled = o.optBoolean("linkEnabled", false),
                savedVsId = o.optString("savedVsId", ""),
                timeSigNumerator = o.optInt("timeSigNumerator", 4),
                timeSigDenominator = o.optInt("timeSigDenominator", 4),
                mixerPresetIndex = o.optInt("mixerPresetIndex", 0)
            )
        } catch (_: Throwable) {
            SongLinkConfig(songId)
        }
    }

    fun saveSongLinkConfig(context: Context, config: SongLinkConfig) {
        val prefs = context.getSharedPreferences(PREFS_EXT, Context.MODE_PRIVATE)
        val root = try {
            JSONObject(prefs.getString(KEY_SONG_LINKS, "{}") ?: "{}")
        } catch (_: Throwable) {
            JSONObject()
        }
        root.put(config.songId, JSONObject().apply {
            put("linkEnabled", config.linkEnabled)
            put("savedVsId", config.savedVsId)
            put("timeSigNumerator", config.timeSigNumerator)
            put("timeSigDenominator", config.timeSigDenominator)
            put("mixerPresetIndex", config.mixerPresetIndex)
        })
        prefs.edit().putString(KEY_SONG_LINKS, root.toString()).apply()
    }

    // ==================== BUSCA ONLINE DE LETRAS (LRCLIB) ====================
    suspend fun fetchOnlineLyrics(songTitle: String, artistHint: String = ""): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val queryText = listOf(songTitle.trim(), artistHint.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                if (queryText.isBlank()) {
                    return@withContext Result.failure(Exception("Informe o nome da música."))
                }
                val encoded = URLEncoder.encode(queryText, "UTF-8")
                val url = URL("https://lrclib.net/api/search?q=$encoded")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("User-Agent", "StageReaper-Android/2.0")
                }

                val code = conn.responseCode
                if (code != 200) {
                    return@withContext Result.failure(Exception("Servidor indisponível (HTTP $code)."))
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                if (arr.length() == 0) {
                    return@withContext Result.failure(Exception("Letra não encontrada para \"$queryText\"."))
                }

                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val plain = item.optString("plainLyrics", "").trim()
                    if (plain.isNotEmpty()) {
                        val trackName = item.optString("trackName", songTitle)
                        val artistName = item.optString("artistName", "")
                        val header = if (artistName.isNotEmpty()) "$trackName - $artistName\n\n" else "$trackName\n\n"
                        return@withContext Result.success(header + plain)
                    }
                }
                Result.failure(Exception("Nenhuma letra em texto disponível."))
            } catch (t: Throwable) {
                Result.failure(Exception("Sem conexão ou erro na busca: ${t.message}"))
            }
        }

    // ==================== CONTROLE UNIVERSAL DE MÍDIA (SPOTIFY) ====================
    fun sendExternalMediaCommand(context: Context, keyCode: Int) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (_: Throwable) {
        }
    }
}
